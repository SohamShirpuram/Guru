package com.janaseva.queue;

import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.routing.RoutingService;
import com.janaseva.severity.SeverityService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
class Module6To8SeverityRoutingQueueIT {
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
    @Autowired CategoryService categories;
    @Autowired GrievanceService grievances;
    @Autowired SeverityService severity;
    @Autowired RoutingService routing;
    @Autowired QueueService queues;

    @Test
    void severitySafetyFloorRoutingAndSequentialQueueConcurrency() throws Exception {
        UUID muni = UUID.randomUUID();
        UUID otherMuni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID otherDept = UUID.randomUUID();
        UUID ward1 = UUID.randomUUID();
        UUID ward2 = UUID.randomUUID();
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", otherMuni, "M-" + otherMuni.toString().substring(0, 6).toUpperCase(), "Other");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Electrical");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", otherDept, otherMuni, "D-" + otherDept.toString().substring(0, 6).toUpperCase(), "OtherDept");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward1, muni, "W1", "Ward 1");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward2, muni, "W2", "Ward 2");

        UUID catId = categories.createCategory(null, new CategoryService.CreateCategoryCommand(
                muni, null, "STREET_LIGHT_" + muni.toString().substring(0, 4).toUpperCase(),
                "Street Light", "à¤ªà¤¥à¤¦à¤¿à¤µà¥‡", "à¤¸à¥à¤Ÿà¥à¤°à¥€à¤Ÿ à¤²à¤¾à¤‡à¤Ÿ", dept, null, "MODERATE", false, 48, 24));

        UUID citizen = UUID.randomUUID();
        UUID officer = UUID.randomUUID();

        // Submit 3 complaints in ward1 (same lane) and 1 in ward2 (independent lane)
        List<UUID> w1Ids = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            var g = grievances.submit(new GrievanceService.SubmitCommand(
                    muni, ward1, catId, null, citizen, "CITIZEN", null,
                    "Pole spark " + i, i == 0 ? "Exposed electric shock hazard" : "Dark street",
                    "TEXT", AppLanguage.EN, "Ward 1", null, null, null, "MODERATE", null, null), "q-w1-" + i);
            if (i == 0) {
                var assessed = severity.assess(g.id(), "Exposed electric shock hazard", "MODERATE", "MINOR");
                assertEquals("MAJOR", assessed.severity());
                assertTrue(assessed.sensitiveFlag());
            }
            // Invalid cross-muni AI recommendation is rejected and falls back to deterministic dept
            var route = routing.route(g.id(), otherDept);
            assertEquals(dept, route.departmentId());
            assertEquals("DETERMINISTIC", route.source());
            queues.enqueue(g.id());
            w1Ids.add(g.id());
        }

        // Cross-jurisdiction reassignment rejected
        BusinessException cross = assertThrows(BusinessException.class,
                () -> routing.reassign(w1Ids.getFirst(), officer, otherDept, null, "Try cross-muni"));
        assertEquals(HttpStatus.FORBIDDEN, cross.status());

        // Missing override reason rejected
        assertThrows(BusinessException.class,
                () -> severity.overrideSeverity(w1Ids.getFirst(), officer, "CRITICAL", "   ", true));

        // 25-thread concurrent claim on ward1 lane: exactly 1 succeeds (FIFO first)
        String lane1 = QueueService.laneKey(muni, ward1, dept);
        var pool = Executors.newFixedThreadPool(25);
        List<Callable<Boolean>> tasks = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            tasks.add(() -> queues.claimNextOrdinary(lane1, officer).isPresent());
        }
        List<Future<Boolean>> futures = pool.invokeAll(tasks);
        pool.shutdown();
        long claimed = futures.stream().filter(f -> {
            try { return f.get(); } catch (Exception e) { return false; }
        }).count();
        assertEquals(1, claimed);

        // Independent lane ward2 can still claim concurrently
        var gW2 = grievances.submit(new GrievanceService.SubmitCommand(
                muni, ward2, catId, null, citizen, "CITIZEN", null,
                "Ward 2 light", "Pole out", "TEXT", AppLanguage.EN, "Ward 2", null, null, null, "MODERATE", null, null), "q-w2");
        routing.route(gW2.id(), null);
        queues.enqueue(gW2.id());
        assertTrue(queues.claimNextOrdinary(QueueService.laneKey(muni, ward2, dept), officer).isPresent());

        // Release first in ward1, then second in FIFO order can be claimed
        queues.release(w1Ids.getFirst(), officer, "Resolved");
        var secondClaim = queues.claimNextOrdinary(lane1, officer);
        assertTrue(secondClaim.isPresent());
        assertEquals(w1Ids.get(1), secondClaim.get().grievanceId());

        // Owner queue position works; non-owner rejected
        assertTrue(queues.positionForOwner(w1Ids.get(2), citizen) >= 1);
        assertThrows(BusinessException.class, () -> queues.positionForOwner(w1Ids.get(2), UUID.randomUUID()));
    }
}
