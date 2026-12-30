package com.janaseva;

import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import static org.junit.jupiter.api.Assertions.*;

@org.springframework.test.context.ActiveProfiles("test")
@org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
@org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
@Testcontainers
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = "JANA_ORIGINS=https://trusted.example")
class FoundationIT {
    static final String password = UUID.randomUUID().toString();
    @Container static final PostgreSQLContainer db = new PostgreSQLContainer(org.testcontainers.utility.DockerImageName.parse("pgvector/pgvector:pg17").asCompatibleSubstituteFor("postgres"))
        .withPassword(password);
    @Container static final GenericContainer<?> cache = new GenericContainer<>("redis:7-alpine")
        .withExposedPorts(6379).withCommand("redis-server", "--requirepass", password);

    @DynamicPropertySource
    static void connections(DynamicPropertyRegistry r) {
        r.add("spring.flyway.user", db::getUsername);
        r.add("spring.flyway.password", db::getPassword);
        r.add("spring.datasource.url", db::getJdbcUrl);
        r.add("spring.datasource.username", db::getUsername);
        r.add("spring.datasource.password", db::getPassword);
        r.add("spring.data.redis.host", cache::getHost);
        r.add("spring.data.redis.port", cache::getFirstMappedPort);
        r.add("spring.data.redis.password", () -> password);
    }

    @Test void connected(@Autowired DataSource sql, @Autowired StringRedisTemplate redis) throws Exception {
        try (var c = sql.getConnection()) {
            assertEquals(17, c.getMetaData().getDatabaseMajorVersion());
        }
        try (var c = redis.getConnectionFactory().getConnection()) {
            assertEquals("PONG", c.ping());
        }
    }

    @Test void emptyByDefault(@Autowired org.springframework.jdbc.core.JdbcTemplate sql) {
        for (String table : java.util.List.of("users","user_credentials","user_role_assignments",
                "role_permissions","service_accounts","service_permissions","account_invitations"))
            assertEquals(0, sql.queryForObject("select count(*) from foundation." + table, Integer.class));
    }

    @Test void migration(@Autowired org.flywaydb.core.Flyway flyway) {
        flyway.validate();
        var applied = java.util.Arrays.stream(flyway.info().applied())
                .filter(m -> m.getScript().endsWith(".sql")).toList();
        assertEquals(18, applied.size());
        assertEquals(-964167677, applied.getFirst().getChecksum());
        var checksum = applied.getLast().getChecksum();
        assertNotNull(checksum);
        assertEquals(0, flyway.migrate().migrationsExecuted);
        assertEquals(checksum, flyway.info().current().getChecksum());
        var invalid = org.flywaydb.core.Flyway.configure()
                .dataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword())
                .schemas("invalid_fixture").locations("classpath:broken").load();
        assertThrows(org.flywaydb.core.api.FlywayException.class, invalid::migrate);
        flyway.validate();
    }

    @Autowired org.springframework.test.web.servlet.MockMvc mvc;

    @Test void health() throws Exception {
        mvc.perform(get("/actuator/health").secure(true)).andExpect(status().isOk())
                .andExpect(content().string("{\"status\":\"UP\"}"))
                .andExpect(header().string("X-Content-Type-Options","nosniff"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().exists("Strict-Transport-Security"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"/login","/error","/api/citizen","/internal",
        "/api/public", "/api/auth", "/api/guest", "/api/grievances", "/api/applications",
        "/api/documents", "/api/ai/inference", "/api/ai", "/actuator/env","/actuator/metrics","/actuator/health/db","/api/officer","/admin","/webhook"})
    void denied(String path) throws Exception {
        mvc.perform(get(path)).andExpect(status().isUnauthorized())
                .andExpect(content().string("{\"status\":401}"));
        mvc.perform(get(path).with(user("fixture").roles("ADMIN"))).andExpect(status().isForbidden());
    }

    @Test void noDefaultUser(@Autowired org.springframework.context.ApplicationContext ctx) {
        assertTrue(ctx.getBeansOfType(org.springframework.security.core.userdetails.UserDetailsService.class).isEmpty());
    }

    @Test void csrfProtection() throws Exception {
        mvc.perform(post("/actuator/health")).andExpect(status().isForbidden());
        mvc.perform(post("/api").with(csrf())).andExpect(status().isUnauthorized());
    }

    @Test void origins() throws Exception {
        mvc.perform(options("/api").header("Origin","https://trusted.example")
                .header("Access-Control-Request-Method","POST")).andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin","https://trusted.example"));
        mvc.perform(get("/actuator/health").header("Origin","https://other.example"))
                .andExpect(status().isForbidden());
    }

    @Test void correlation(org.springframework.boot.test.system.CapturedOutput output) throws Exception {
        String id = UUID.randomUUID().toString();
        String sentinel = "private-fixture-" + UUID.randomUUID();
        mvc.perform(get("/internal").header(RequestTrace.HEADER, id)
            .header("Authorization", "Bearer " + sentinel)).andExpect(header().string(RequestTrace.HEADER,id));
        org.slf4j.LoggerFactory.getLogger(FoundationIT.class).error(sentinel, new RuntimeException(sentinel));
        assertTrue(output.getAll().contains(id));
        assertFalse(output.getAll().contains(sentinel));
        for (String unsafe : new String[]{null, "bad\r\nforged"}) {
            var request = get("/actuator/health");
            if (unsafe != null) request.header(RequestTrace.HEADER,unsafe);
            UUID.fromString(mvc.perform(request).andReturn().getResponse().getHeader(RequestTrace.HEADER));
        }
        assertNull(org.slf4j.MDC.get("correlation"));
    }
}
