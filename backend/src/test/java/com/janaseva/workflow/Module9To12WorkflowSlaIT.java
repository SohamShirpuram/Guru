package com.janaseva.workflow;

import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.grievance.DuplicateDetectionService;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.grievance.OfficerComplaintService;
import com.janaseva.queue.QueueService;
import com.janaseva.routing.RoutingService;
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
class Module9To12WorkflowSlaIT {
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
    @Autowired DuplicateDetectionService duplicates;
    @Autowired OfficerComplaintService officerService;
    @Autowired ComplaintWorkflowService workflow;
    @Autowired SlaService sla;

    @Test
    void duplicatesOfficerScopeStateMachineAndSla() {
        UUID muni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID sec = UUID.randomUUID();
        UUID ward = UUID.randomUUID();
        UUID officerUser = UUID.randomUUID();
        UUID officerProf = UUID.randomUUID();
        UUID assignmentId = UUID.randomUUID();
        UUID citizen1 = UUID.randomUUID();
        UUID citizen2 = UUID.randomUUID();

        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Roads");
        jdbc.update("insert into foundation.sub_departments(id, department_id, code, name) values (?, ?, ?, ?)", sec, dept, "S-" + sec.toString().substring(0, 6).toUpperCase(), "Potholes");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward, muni, "W1", "Ward 1");
        jdbc.update("insert into foundation.users(id, status) values (?, 'ACTIVE')", officerUser);
        jdbc.update("insert into foundation.officer_profiles(id, user_id, code) values (?, ?, ?)", officerProf, officerUser, "OFF-" + officerProf.toString().substring(0, 6).toUpperCase());
        jdbc.update("insert into foundation.officer_assignments(id, officer_id, municipality_id, department_id, section_id, ward_id, scope) values (?, ?, ?, ?, ?, ?, 'SECTION')",
                assignmentId, officerProf, muni, dept, sec, ward);

        UUID catId = categories.createCategory(null, new CategoryService.CreateCategoryCommand(
                muni, null, "POTHOLE_" + muni.toString().substring(0, 4).toUpperCase(),
                "Pothole", "à¤–à¤¡à¥à¤¡à¥‡", "à¤—à¤¡à¥à¤¢à¤¾", dept, sec, "MODERATE", false, 48, 24));

        var g1 = grievances.submit(new GrievanceService.SubmitCommand(
                muni, ward, catId, null, citizen1, "CITIZEN", null,
                "Big pothole!", "Main road pothole near school", "TEXT", AppLanguage.EN, "Ward 1", null, null, null, "MODERATE", null, null), "w-1");
        var g2 = grievances.submit(new GrievanceService.SubmitCommand(
                muni, ward, catId, null, citizen2, "CITIZEN", null,
                "Big pothole", "Main road pothole near school.", "TEXT", AppLanguage.EN, "Ward 1", null, null, null, "MODERATE", null, null), "w-2");

        routing.route(g1.id(), null);
        routing.route(g2.id(), null);
        queues.enqueue(g1.id());
        queues.enqueue(g2.id());

        // Duplicate detection flags g1 as candidate for g2 without auto-deleting
        var flags = duplicates.detectCandidates(g2.id());
        assertTrue(flags.contains(g1.id()));
        assertEquals("QUEUED", grievances.getOwned(g2.id(), citizen2).status());

        // Officer links g2 as duplicate of g1 -> soft-archived + removed from queue
        duplicates.linkDuplicate(g2.id(), g1.id(), officerUser, "Confirmed duplicate report");
        assertThrows(BusinessException.class, () -> grievances.getOwned(g2.id(), citizen2));

        // Scoped officer assignment + internal vs citizen-visible notes
        assertTrue(officerService.listScoped(officerUser, assignmentId).contains(g1.id()));
        assertThrows(BusinessException.class, () -> officerService.listScoped(UUID.randomUUID(), assignmentId));
        officerService.acceptAndAssign(g1.id(), officerUser, assignmentId);
        officerService.addNote(g1.id(), officerUser, assignmentId, "INTERNAL", "Internal inspection note");
        officerService.addNote(g1.id(), officerUser, assignmentId, "CITIZEN_VISIBLE", "Repair crew dispatched");
        var visibleNotes = officerService.citizenVisibleNotes(g1.id(), citizen1);
        assertEquals(1, visibleNotes.size());
        assertEquals("Repair crew dispatched", visibleNotes.getFirst());

        // State machine: AI cannot resolve; invalid transition rejected; valid transitions + reopen work
        BusinessException aiBlocked = assertThrows(BusinessException.class,
                () -> workflow.transition(g1.id(), UUID.randomUUID(), "AI", "RESOLVED", "Auto resolve"));
        assertEquals(HttpStatus.FORBIDDEN, aiBlocked.status());
        assertThrows(BusinessException.class,
                () -> workflow.transition(g1.id(), officerUser, "OFFICER", "REOPENED", "Not resolved yet"));

        workflow.transition(g1.id(), officerUser, "OFFICER", "IN_PROGRESS", "Work started");
        workflow.transition(g1.id(), officerUser, "OFFICER", "RESOLVED", "Pothole filled");
        workflow.transition(g1.id(), citizen1, "CITIZEN", "REOPENED", "Reopened after rain");
        assertEquals("REOPENED", grievances.getOwned(g1.id(), citizen1).status());

        // SLA start, pause/resume, escalation deduplication, and honest insufficient-history estimate
        sla.startSla(g1.id(), 48, 24);
        sla.pause(g1.id());
        sla.resume(g1.id());
        jdbc.update("update foundation.sla_records set escalation_at = now() - interval '1 hour' where grievance_id = ?", g1.id());
        assertTrue(sla.checkAndEscalate(g1.id()));
        assertFalse(sla.checkAndEscalate(g1.id())); // deduplicated

        var est = sla.estimateResolution(muni, catId, 48);
        assertEquals(48, est.estimatedHours());
        assertEquals("HIGH_INSUFFICIENT_HISTORY", est.uncertainty());
    }
}
