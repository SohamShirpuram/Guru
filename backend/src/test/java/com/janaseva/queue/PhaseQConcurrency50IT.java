package com.janaseva.queue;

import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.routing.RoutingService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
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
class PhaseQConcurrency50IT {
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
    @Autowired RoutingService routing;
    @Autowired QueueService queues;

    @Test
    void concurrencyAt10_25_50Operations() throws Exception {
        UUID muni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID ward = UUID.randomUUID();
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Roads");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward, muni, "W1", "Ward 1");
        UUID catId = categories.createCategory(null, new CategoryService.CreateCategoryCommand(
                muni, null, "PERF_" + muni.toString().substring(0, 4).toUpperCase(),
                "Perf Cat", "à¤¶à¥à¤°à¥‡à¤£à¥€", "à¤¶à¥à¤°à¥‡à¤£à¥€", dept, null, "MODERATE", false, 48, 24));

        for (int level : List.of(10, 25, 50)) {
            long startNs = System.nanoTime();
            var pool = Executors.newFixedThreadPool(Math.min(level, 16));
            List<Callable<UUID>> tasks = new ArrayList<>();
            for (int i = 0; i < level; i++) {
                final int idx = i;
                tasks.add(() -> {
                    UUID owner = UUID.randomUUID();
                    var g = grievances.submit(new GrievanceService.SubmitCommand(
                            muni, ward, catId, null, owner, "CITIZEN", null,
                            "Conc " + level + "-" + idx, "Desc", "TEXT", AppLanguage.EN,
                            "Ward 1", null, null, null, "MODERATE", null, null),
                            "perf-" + level + "-" + idx);
                    routing.route(g.id(), null);
                    queues.enqueue(g.id());
                    return g.id();
                });
            }
            List<Future<UUID>> results = pool.invokeAll(tasks);
            pool.shutdown();
            for (var f : results) {
                assertNotNull(f.get());
            }
            long elapsedMs = (System.nanoTime() - startNs) / 1_000_000;
            System.out.println("CONCURRENCY_LEVEL=" + level + " elapsed_ms=" + elapsedMs);
            assertTrue(elapsedMs < 30_000);
        }
    }
}
