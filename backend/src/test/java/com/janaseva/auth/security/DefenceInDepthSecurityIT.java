package com.janaseva.auth.security;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.janaseva.common.BusinessException;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@ActiveProfiles("test")
@AutoConfigureMockMvc
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "JANA_ORIGINS=https://trusted.example")
class DefenceInDepthSecurityIT {
    static final String PASSWORD = UUID.randomUUID().toString();

    @Container
    static final PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
            .withPassword(PASSWORD);

    @Container
    static final GenericContainer<?> cache = new GenericContainer<>("redis:7-alpine")
            .withExposedPorts(6379)
            .withCommand("redis-server", "--requirepass", PASSWORD);

    @DynamicPropertySource
    static void connections(DynamicPropertyRegistry r) {
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.data.redis.host", cache::getHost);
        r.add("spring.data.redis.port", cache::getFirstMappedPort);
        r.add("spring.data.redis.password", () -> PASSWORD);
    }

    @Autowired MockMvc mvc;
    @Autowired StringRedisTemplate redis;
    @Autowired DistributedRateLimiter rateLimiter;
    @Autowired SecurityMonitorService securityMonitor;
    @Autowired JdbcTemplate jdbc;

    @Test
    void ssrfValidatorBlocksPrivateAndNonHttpsTargets() {
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("http://gmail.googleapis.com/upload", Set.of("gmail.googleapis.com")));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://user:pass@1.1.1.1/", Set.of("1.1.1.1")));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://127.0.0.1/admin", null));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://169.254.169.254/latest/meta-data/", null));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://10.0.0.5/internal", null));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://192.168.1.1/router", null));
        assertThrows(BusinessException.class,
                () -> OutboundUrlValidator.validateHttpsPublic("https://1.1.1.1/test", Set.of("gmail.googleapis.com")));

        var ok = OutboundUrlValidator.validateHttpsPublic("https://1.1.1.1/test", Set.of("1.1.1.1"));
        assertEquals("https", ok.getScheme());
    }

    @Test
    void turnstileValidatesActionReplayAndProdDummyRejection() {
        var env = new MockEnvironment().withProperty("spring.profiles.active", "prod");
        env.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class, () -> new TurnstileService(
                env, redis, true, "1x00000000000000000000AA", "https://challenges.cloudflare.com/turnstile/v0/siteverify", "app.example"));

        var svc = new TurnstileService(
                env, redis, true, "real-turnstile-secret-key-value",
                "https://challenges.cloudflare.com/turnstile/v0/siteverify", "app.example");

        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        svc.setClientForTest(builder.build());

        server.expect(requestTo("https://challenges.cloudflare.com/turnstile/v0/siteverify"))
                .andRespond(withSuccess("""
                        {"success":true,"action":"register","hostname":"app.example"}
                        """, MediaType.APPLICATION_JSON));

        String token = "valid-turnstile-token-" + UUID.randomUUID();
        svc.verify(token, "203.0.113.10", "register");
        server.verify();

        // Replay of identical token must be rejected
        BusinessException replay = assertThrows(BusinessException.class,
                () -> svc.verify(token, "203.0.113.10", "register"));
        assertEquals(HttpStatus.FORBIDDEN, replay.status());

        // Dummy token rejected in production
        BusinessException dummy = assertThrows(BusinessException.class,
                () -> svc.verify("XXXX.DUMMY.TOKEN.XXXX", "203.0.113.10", "register"));
        assertEquals(HttpStatus.FORBIDDEN, dummy.status());
    }

    @Test
    void distributedRateLimiterEnforcesLimitsAndFailClosedOutage() {
        String key = "test-" + UUID.randomUUID();
        rateLimiter.check(DistributedRateLimiter.Category.AUTH_LOGIN, key, 2, 60);
        rateLimiter.check(DistributedRateLimiter.Category.AUTH_LOGIN, key, 2, 60);
        BusinessException limited = assertThrows(BusinessException.class,
                () -> rateLimiter.check(DistributedRateLimiter.Category.AUTH_LOGIN, key, 2, 60));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, limited.status());

        StringRedisTemplate brokenRedis = mock(StringRedisTemplate.class);
        when(brokenRedis.execute(any(), anyList(), any())).thenThrow(new RuntimeException("Redis down"));
        var outageLimiter = new DistributedRateLimiter(brokenRedis);

        BusinessException failClosed = assertThrows(BusinessException.class,
                () -> outageLimiter.check(DistributedRateLimiter.Category.OTP_VERIFY, key, 5, 60));
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, failClosed.status());

        assertDoesNotThrow(() -> outageLimiter.check(DistributedRateLimiter.Category.SEARCH, key, 5, 60));
    }

    @Test
    void securityMonitorAuditChainDetectsTampering() {
        UUID id1 = securityMonitor.recordDetection(
                "OTP_ABUSE", SecurityMonitorService.Severity.HIGH, null, "ip:203.0.113.9", "Too many attempts");
        UUID id2 = securityMonitor.recordDetection(
                "IDOR_ATTEMPT", SecurityMonitorService.Severity.CRITICAL, UUID.randomUUID(), "user:test", "Cross-ward access");
        assertNotNull(id1);
        assertNotNull(id2);
        assertTrue(securityMonitor.verifyChainIntegrity());

        String originalHmac = jdbc.queryForObject(
                "select entry_hmac from foundation.audit_chain where event_ref = ?", String.class, id2);
        jdbc.update("update foundation.audit_chain set entry_hmac = ? where event_ref = ?", "f".repeat(64), id2);
        try {
            assertFalse(securityMonitor.verifyChainIntegrity());
        } finally {
            jdbc.update("update foundation.audit_chain set entry_hmac = ? where event_ref = ?", originalHmac, id2);
        }
        assertTrue(securityMonitor.verifyChainIntegrity());
    }

    @Test
    void gatewayEnforcesHeadersInputValidationAndDefaultDeny() throws Exception {
        mvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("Permissions-Policy", "geolocation=(), microphone=(), camera=()"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"));

        // Malformed JSON -> 400 without stack trace
        mvc.perform(post("/api/v1/auth/citizen/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{bad-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.trace").doesNotExist());

        // Unsupported Content-Type -> 415
        mvc.perform(post("/api/v1/auth/citizen/login")
                        .with(csrf())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("email=a@b.com"))
                .andExpect(status().isUnsupportedMediaType());

        // SQLi / XSS payloads must not cause 500
        mvc.perform(post("/api/v1/auth/citizen/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"' OR 1=1 --\",\"password\":\"<script>alert(1)</script>\"}"))
                .andExpect(status().is4xxClientError());

        // Unauthenticated business endpoint blocked
        mvc.perform(get("/api/v1/grievances"))
                .andExpect(status().isUnauthorized());
    }
}
