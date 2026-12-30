package com.janaseva.common;

import com.janaseva.ai.MockAiGuard;
import com.janaseva.audit.BusinessAuditService;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class Module1FoundationIT {
    @Container static final PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"));
    @Container static final GenericContainer<?> cache = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.data.redis.host", cache::getHost);
        r.add("spring.data.redis.port", () -> cache.getMappedPort(6379));
    }

    @Autowired IdempotencyService idempotency;
    @Autowired OutboxService outbox;
    @Autowired OutboxProcessor processor;
    @Autowired BusinessAuditService audit;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;
    @Autowired FeatureFlags flags;

    @Test
    void idempotencyAndConflict() {
        UUID actor = UUID.randomUUID();
        String key = "req-" + UUID.randomUUID();
        assertTrue(idempotency.findExisting(actor, "CREATE_GRIEVANCE", key, "{\"a\":1}").isEmpty());
        idempotency.save(actor, "CREATE_GRIEVANCE", key, "{\"a\":1}", 201, "{\"id\":\"1\"}");
        var hit = idempotency.findExisting(actor, "CREATE_GRIEVANCE", key, "{\"a\":1}");
        assertTrue(hit.isPresent());
        assertEquals(201, hit.get().status());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> idempotency.findExisting(actor, "CREATE_GRIEVANCE", key, "{\"a\":2}"));
        assertEquals(HttpStatus.CONFLICT, ex.status());
    }

    @Test
    void outboxRollbackAndRetryRecovery() {
        UUID aggId = UUID.randomUUID();
        var tx = new TransactionTemplate(txManager);
        assertThrows(RuntimeException.class, () -> tx.executeWithoutResult(s -> {
            outbox.enqueue("GRIEVANCE", aggId, "TEST_EVENT", "{}");
            throw new RuntimeException("force rollback");
        }));
        Integer rolledBack = jdbc.queryForObject(
                "select count(*) from foundation.transactional_outbox where aggregate_id = ?", Integer.class, aggId);
        assertEquals(0, rolledBack);

        tx.executeWithoutResult(s -> outbox.enqueue("GRIEVANCE", aggId, "RETRY_EVENT", "{\"ok\":true}"));
        AtomicInteger calls = new AtomicInteger(0);
        processor.registerHandler("RETRY_EVENT", ev -> {
            if (calls.incrementAndGet() == 1) throw new IllegalStateException("transient");
        });
        assertEquals(1, processor.processBatch(5));
        String statusAfterFail = jdbc.queryForObject(
                "select status from foundation.transactional_outbox where aggregate_id = ?", String.class, aggId);
        assertEquals("PENDING", statusAfterFail);

        // Simulate restart / next poll window
        jdbc.update("update foundation.transactional_outbox set next_attempt_at = now() - interval '1 second' where aggregate_id = ?", aggId);
        assertEquals(1, processor.processBatch(5));
        String statusProcessed = jdbc.queryForObject(
                "select status from foundation.transactional_outbox where aggregate_id = ?", String.class, aggId);
        assertEquals("PROCESSED", statusProcessed);
    }

    @Test
    void circuitBreakerFlagsAuditAndPagination() {
        var cb = new ResilienceExecutor(2, 60_000, Clock.systemUTC());
        assertEquals("fallback", cb.executeWithRetry(2, () -> { throw new RuntimeException("down"); }, () -> "fallback"));
        assertEquals(ResilienceExecutor.State.CLOSED, cb.state());
        assertEquals("fallback", cb.executeWithRetry(1, () -> { throw new RuntimeException("down"); }, () -> "fallback"));
        assertEquals(ResilienceExecutor.State.OPEN, cb.state());
        assertEquals("open-fallback", cb.executeWithRetry(1, () -> "live", () -> "open-fallback"));

        assertFalse(flags.isBusinessApiEnabled());
        assertEquals("MOCK", flags.getAiMode());

        var prodEnv = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        var prodFlags = new FeatureFlags();
        prodFlags.setAiMode("MOCK");
        assertThrows(IllegalStateException.class, () -> {
            var guard = new MockAiGuard(prodEnv, prodFlags);
            // invoke package-private @PostConstruct check via reflection or direct call
            var m = MockAiGuard.class.getDeclaredMethod("validate");
            m.setAccessible(true);
            try { m.invoke(guard); } catch (java.lang.reflect.InvocationTargetException ite) { throw (RuntimeException) ite.getCause(); }
        });

        audit.record(null, "SYSTEM", "FOUNDATION_CHECK", "SYSTEM", null, "Module 1 check");
        Integer auditCount = jdbc.queryForObject(
                "select count(*) from foundation.business_audit_events where action = 'FOUNDATION_CHECK'", Integer.class);
        assertEquals(1, auditCount);

        var page = new PageQuery(0, 10, "created_at", "ASC");
        assertEquals("created_at ASC", page.validatedOrderBy(Set.of("created_at", "status"), "created_at"));
        assertEquals(AppLanguage.MR, AppLanguage.fromHeader("mr-IN"));
    }
}
