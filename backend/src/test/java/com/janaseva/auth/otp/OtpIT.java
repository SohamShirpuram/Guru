package com.janaseva.auth.otp;

import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "jana.otp.mock-enabled=true",
        "jana.otp.resend-cooldown-seconds=2",
        "jana.otp.max-sends-per-hour=5",
        "jana.otp.max-attempts=5",
        "jana.otp.max-verify-per-hour=12",
        "jana.otp.ttl-seconds=300",
        "JANA_OTP_HMAC_SECRET=test-only-hmac-secret-at-least-32-chars"
})
@ExtendWith(OutputCaptureExtension.class)
@Testcontainers
@ActiveProfiles("test")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class OtpIT {
    static final String password = UUID.randomUUID().toString();
    @Container static PostgreSQLContainer pg = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres")).withPassword(password);
    @Container static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379)
            .withEnv("REDISCLI_AUTH", password)
            .withCommand("sh", "-ec", """
                while true; do
                  while test -e /tmp/offline; do sleep 0.1; done
                  redis-server --requirepass "$REDISCLI_AUTH"
                done
                """);
    static JdbcTemplate sql;
    static final AtomicReference<Instant> time = new AtomicReference<>(Instant.parse("2026-12-30T00:00:00Z"));

    @TestConfiguration
    static class TestClock {
        @Bean @Primary Clock adjustable() {
            return new Clock() {
                public ZoneId getZone() { return ZoneOffset.UTC; }
                public Clock withZone(ZoneId zone) { return Clock.fixed(instant(), zone); }
                public Instant instant() { return time.get(); }
            };
        }
    }

    @DynamicPropertySource
    static void configure(DynamicPropertyRegistry r) {
        if (sql == null) {
            sql = new JdbcTemplate(new DriverManagerDataSource(
                    pg.getJdbcUrl() + (pg.getJdbcUrl().contains("?") ? "&" : "?") + "currentSchema=foundation,public",
                    pg.getUsername(), password));
            sql.execute("create role municipal_app login password '" + password + "'");
            sql.execute("create schema foundation");
            sql.execute("grant usage on schema foundation to municipal_app");
            var base = Flyway.configure().dataSource(pg.getJdbcUrl(), pg.getUsername(), password)
                    .schemas("foundation").target("6").load();
            assertEquals(6, base.migrate().migrationsExecuted);
        }
        r.add("spring.datasource.url", pg::getJdbcUrl);
        r.add("spring.datasource.username", () -> "municipal_app");
        r.add("spring.datasource.password", () -> password);
        r.add("spring.flyway.user", pg::getUsername);
        r.add("spring.flyway.password", () -> password);
        r.add("spring.data.redis.host", redis::getHost);
        r.add("spring.data.redis.port", redis::getFirstMappedPort);
        r.add("spring.data.redis.password", () -> password);
    }

    @Autowired OtpService otpService;
    @Autowired MockOtpDeliveryAdapter mockAdapter;
    @Autowired StringRedisTemplate redisTemplate;
    @Autowired Flyway flyway;

    UUID userId;

    @BeforeEach
    void setup() {
        mockAdapter.clear();
        userId = sql.queryForObject("insert into users(status) values ('ACTIVE') returning id", UUID.class);
        redisTemplate.getConnectionFactory().getConnection().serverCommands().flushDb();
    }

    @Test @Order(1)
    void migrationAuditAndLifecycle(CapturedOutput output) {
        flyway.validate();
        assertEquals("18", flyway.info().current().getVersion().toString());
        assertEquals(0, sql.queryForObject("""
            select count(*) from information_schema.columns
            where table_schema='foundation' and table_name='otp_audit_events'
            and column_name in ('otp_plaintext','otp_digest','secret')
            """, Integer.class));

        UUID txId = UUID.randomUUID();
        var summary = otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, txId, "citizen@example.org", OtpChannel.EMAIL,
                OtpPurpose.EMAIL_VERIFICATION, OtpLanguage.EN, "198.51.100.1", null));
        assertEquals("c***@example.org", summary.maskedDestination());
        assertEquals(OtpDomain.DeliveryStatus.SENT, summary.deliveryStatus());

        String otp = mockAdapter.sent().getLast().otp();
        assertFalse(output.getAll().contains(otp));

        // Cross-purpose, cross-account, cross-channel, wrong tx rejected
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                summary.challengeId(), userId, txId, "citizen@example.org", OtpChannel.EMAIL, OtpPurpose.PASSWORD_RESET, otp)));
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                summary.challengeId(), UUID.randomUUID(), txId, "citizen@example.org", OtpChannel.EMAIL, OtpPurpose.EMAIL_VERIFICATION, otp)));
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                summary.challengeId(), userId, UUID.randomUUID(), "citizen@example.org", OtpChannel.EMAIL, OtpPurpose.EMAIL_VERIFICATION, otp)));

        var receipt = otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                summary.challengeId(), userId, txId, "citizen@example.org", OtpChannel.EMAIL, OtpPurpose.EMAIL_VERIFICATION, otp));
        assertEquals(OtpDomain.OtpVerificationResult.AUDIENCE, receipt.audience());

        // A receipt must not authorize a different destination or channel.
        assertThrows(OtpDomain.OtpException.class, () -> otpService.consumeVerificationResult(
                receipt.receiptId(), OtpPurpose.EMAIL_VERIFICATION, userId, txId, OtpChannel.EMAIL, "other@example.org"));
        assertThrows(OtpDomain.OtpException.class, () -> otpService.consumeVerificationResult(
                receipt.receiptId(), OtpPurpose.EMAIL_VERIFICATION, userId, txId, OtpChannel.SMS, "9876543210"));
        // Single-use consumption + replay protection
        otpService.consumeVerificationResult(receipt.receiptId(), OtpPurpose.EMAIL_VERIFICATION, userId, txId,
                OtpChannel.EMAIL, "citizen@example.org");
        assertThrows(OtpDomain.OtpException.class, () -> otpService.consumeVerificationResult(
                receipt.receiptId(), OtpPurpose.EMAIL_VERIFICATION, userId, txId, OtpChannel.EMAIL, "citizen@example.org"));
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                summary.challengeId(), userId, txId, "citizen@example.org", OtpChannel.EMAIL, OtpPurpose.EMAIL_VERIFICATION, otp)));

        // Audit table stores masked destination and refuses UPDATE from municipal_app
        int auditRows = sql.queryForObject("select count(*) from otp_audit_events where challenge_id=?", Integer.class, summary.challengeId());
        assertTrue(auditRows >= 3);
        assertEquals(0, sql.queryForObject("select count(*) from otp_audit_events where masked_destination='citizen@example.org'", Integer.class));
        assertThrows(DataAccessException.class, () -> sql.execute(
                "SET LOCAL ROLE municipal_app; UPDATE foundation.otp_audit_events SET failure_reason='tamper'; RESET ROLE;"));
    }

    @Test
    void expirationAttemptLockoutAndResendReplacement() throws Exception {
        UUID txId = UUID.randomUUID();
        var s1 = otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, txId, "9876543210", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, OtpLanguage.EN, "198.51.100.2", null));
        String otp1 = mockAdapter.sent().getLast().otp();

        // Advance clock past 5 minutes
        time.updateAndGet(t -> t.plusSeconds(301));
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                s1.challengeId(), userId, txId, "+919876543210", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, otp1)));

        // Wait out 2s cooldown, request replacement, then test 5-attempt lockout
        Thread.sleep(2100);
        var s2 = otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, txId, "+919876543210", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, OtpLanguage.HI, "198.51.100.2", null));
        String otp2 = mockAdapter.sent().getLast().otp();
        String wrong = otp2.equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                    s2.challengeId(), userId, txId, "+919876543210", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, wrong)));
        }
        // 6th attempt even with correct OTP must fail (LOCKED)
        assertThrows(OtpDomain.OtpException.class, () -> otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                s2.challengeId(), userId, txId, "+919876543210", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, otp2)));
    }

    @Test
    void rateLimitingCrossChannelAndConcurrency() throws Exception {
        UUID txId = UUID.randomUUID();
        var s1 = otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, txId, "+919876543211", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, OtpLanguage.EN, "198.51.100.3", null));
        String otp1 = mockAdapter.sent().getLast().otp();

        // Immediate resend blocked by cooldown
        assertThrows(OtpDomain.OtpException.class, () -> otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, txId, "+919876543211", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, OtpLanguage.EN, "198.51.100.3", null)));

        // Concurrent verification of same valid OTP -> exactly 1 succeeds
        try (var pool = Executors.newFixedThreadPool(10)) {
            var barrier = new CyclicBarrier(10);
            var futures = IntStream.range(0, 10).mapToObj(i -> pool.submit(() -> {
                barrier.await(5, TimeUnit.SECONDS);
                try {
                    otpService.verifyOtp(new OtpDomain.OtpVerifyRequest(
                            s1.challengeId(), userId, txId, "+919876543211", OtpChannel.SMS, OtpPurpose.PASSWORDLESS_LOGIN, otp1));
                    return true;
                } catch (OtpDomain.OtpException ex) {
                    return false;
                }
            })).toList();
            int ok = 0;
            for (var f : futures) if (f.get(15, TimeUnit.SECONDS)) ok++;
            assertEquals(1, ok);
        }

        // Cross-channel & cross-purpose hourly limit (already 1 send used; 4 more allowed across distinct channel/purpose pairs)
        OtpChannel[] channels = { OtpChannel.WHATSAPP, OtpChannel.SMS, OtpChannel.WHATSAPP, OtpChannel.SMS };
        OtpPurpose[] purposes = { OtpPurpose.MFA_VERIFICATION, OtpPurpose.PASSWORD_RESET,
                OtpPurpose.ACCOUNT_ACTIVATION, OtpPurpose.SENSITIVE_OPERATION_VERIFICATION };
        for (int i = 0; i < 4; i++) {
            otpService.requestOtp(new OtpDomain.OtpRequest(
                    userId, UUID.randomUUID(), "+919876543211", channels[i], purposes[i], OtpLanguage.EN, "198.51.100.3", null));
        }
        // 6th send in hour must be rejected even on different channel/purpose
        assertThrows(OtpDomain.OtpException.class, () -> otpService.requestOtp(new OtpDomain.OtpRequest(
                userId, UUID.randomUUID(), "+919876543211", OtpChannel.WHATSAPP, OtpPurpose.ACCOUNT_ACTIVATION,
                OtpLanguage.EN, "198.51.100.3", null)));
    }

    @Test @Order(2147483647)
    void redisOutageFailsClosed() throws Exception {
        assertEquals(0, redis.execInContainer("sh", "-ec", "touch /tmp/offline; redis-cli shutdown nosave").getExitCode());
        try {
            assertThrows(OtpDomain.OtpException.class, () -> otpService.requestOtp(new OtpDomain.OtpRequest(
                    userId, UUID.randomUUID(), "outage@example.org", OtpChannel.EMAIL,
                    OtpPurpose.EMAIL_VERIFICATION, OtpLanguage.EN, "198.51.100.4", null)));
        } finally {
            redis.execInContainer("rm", "/tmp/offline");
        }
    }
}
