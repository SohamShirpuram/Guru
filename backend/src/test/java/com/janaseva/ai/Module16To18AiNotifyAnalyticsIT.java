package com.janaseva.ai;

import com.janaseva.analytics.AnalyticsService;
import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.common.FeatureFlags;
import com.janaseva.common.IdempotencyService;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.notification.NotificationService;
import com.janaseva.tracking.TrackingService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.junit.jupiter.api.Assertions.*;

@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class Module16To18AiNotifyAnalyticsIT {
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

    @Autowired JdbcTemplate jdbc;
    @Autowired GuruGatewayService aiGateway;
    @Autowired FeatureFlags flags;
    @Autowired NotificationService notifications;
    @Autowired TrackingService tracking;
    @Autowired AnalyticsService analytics;
    @Autowired CategoryService categories;
    @Autowired GrievanceService grievances;

    @Test
    void aiGatewayNotificationsGuestTrackingAndScopedAnalytics() {
        UUID muni = UUID.randomUUID();
        UUID otherMuni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID ward = UUID.randomUUID();
        UUID adminUser = UUID.randomUUID();
        UUID guestId = UUID.randomUUID();

        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", otherMuni, "M-" + otherMuni.toString().substring(0, 6).toUpperCase(), "Other");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Sanitation");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward, muni, "W1", "Ward 1");
        jdbc.update("insert into foundation.users(id, status) values (?, 'ACTIVE')", adminUser);
        jdbc.update("insert into foundation.admin_profiles(user_id, code) values (?, ?)", adminUser, "ADM-" + adminUser.toString().substring(0, 6).toUpperCase());
        UUID roleId = jdbc.queryForObject("select id from foundation.roles where code = 'MUNICIPAL_ADMIN'", UUID.class);
        jdbc.update("insert into foundation.user_role_assignments(user_id, role_id, scope, municipality_id) values (?, ?, 'MUNICIPAL', ?)",
                adminUser, roleId, muni);

        UUID catId = categories.createCategory(null, new CategoryService.CreateCategoryCommand(
                muni, null, "WASTE_" + muni.toString().substring(0, 4).toUpperCase(),
                "Waste", "à¤•à¤šà¤°à¤¾", "à¤•à¤šà¤°à¤¾", dept, null, "MINOR", true, 48, 24));

        String rawGuestToken = "guest-secret-" + UUID.randomUUID();
        var g = grievances.submit(new GrievanceService.SubmitCommand(
                muni, ward, catId, null, guestId, "GUEST", IdempotencyService.sha256(rawGuestToken),
                "Garbage pile", "Overflowing bin in Ward 1", "TEXT", AppLanguage.EN, "Ward 1", null, null, null, "MINOR", null, null), "ai-1");

        // AI Gateway: blocks credentials; returns MOCK when MOCK; returns FALLBACK when DISABLED
        assertThrows(BusinessException.class,
                () -> aiGateway.assess("GRIEVANCE", g.id(), GuruGatewayService.Capability.SUMMARIZATION, "password=123"));
        var mockRes = aiGateway.assess("GRIEVANCE", g.id(), GuruGatewayService.Capability.CATEGORY_RECOMMENDATION, "Overflowing bin");
        assertTrue(mockRes.simulated());
        assertEquals("MOCK", mockRes.mode());

        flags.setAiMode("DISABLED");
        var disabledRes = aiGateway.assess("GRIEVANCE", g.id(), GuruGatewayService.Capability.SUMMARIZATION, "Overflowing bin");
        assertEquals("FALLBACK", disabledRes.status());
        flags.setAiMode("MOCK");

        // Notifications deduplication
        UUID n1 = notifications.sendDeduplicated(guestId, "IN_APP", "SUBMITTED", "GRIEVANCE", g.id(),
                "dedup-" + g.id(), "Submitted", "Your grievance was submitted");
        UUID n2 = notifications.sendDeduplicated(guestId, "IN_APP", "SUBMITTED", "GRIEVANCE", g.id(),
                "dedup-" + g.id(), "Submitted", "Your grievance was submitted");
        assertEquals(n1, n2);
        assertEquals(1, notifications.listForRecipient(guestId).size());

        // Guest tracking requires unguessable token
        assertThrows(BusinessException.class, () -> tracking.trackForGuest(g.publicRef(), "wrong-token"));
        assertEquals(g.publicRef(), tracking.trackForGuest(g.publicRef(), rawGuestToken).publicRef());

        // Scoped analytics succeeds for authorized municipality and denies cross-municipality
        var sum = analytics.summary(adminUser, muni);
        assertEquals(1, sum.totalGrievances());
        assertEquals(2, sum.aiAssessments());
        BusinessException cross = assertThrows(BusinessException.class, () -> analytics.summary(adminUser, otherMuni));
        assertEquals(HttpStatus.FORBIDDEN, cross.status());
    }
}
