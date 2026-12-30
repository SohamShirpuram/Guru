package com.janaseva.grievance;

import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.conversation.ConversationService;
import com.janaseva.draft.DraftService;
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
class Module2To5IntakeAndDraftIT {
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
    @Autowired ConversationService conversations;
    @Autowired DraftService drafts;

    private record Fixture(UUID muniId, UUID otherMuniId, UUID deptId, UUID sectionId, UUID wardId, UUID otherWardId, UUID catId) {}

    private Fixture seedHierarchy(boolean guestEligible, String defaultSeverity) {
        UUID muni = UUID.randomUUID();
        UUID otherMuni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID sec = UUID.randomUUID();
        UUID ward = UUID.randomUUID();
        UUID otherWard = UUID.randomUUID();
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", otherMuni, "M-" + otherMuni.toString().substring(0, 6).toUpperCase(), "Other");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Water Supply");
        jdbc.update("insert into foundation.sub_departments(id, department_id, code, name) values (?, ?, ?, ?)", sec, dept, "S-" + sec.toString().substring(0, 6).toUpperCase(), "Distribution");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", ward, muni, "W1", "Ward 1");
        jdbc.update("insert into foundation.wards(id, municipality_id, code, name) values (?, ?, ?, ?)", otherWard, otherMuni, "W9", "Other Ward");

        UUID cat = categories.createCategory(null, new CategoryService.CreateCategoryCommand(
                muni, null, "WATER_LEAK_" + muni.toString().substring(0, 4).toUpperCase(),
                "Pipe Leak", "पाणी गळती", "पानी रिसाव",
                dept, sec, defaultSeverity, guestEligible, 48, 24));
        return new Fixture(muni, otherMuni, dept, sec, ward, otherWard, cat);
    }

    @Test
    void categoryMasterMultilingualAndCrossMuniIsolation() {
        var f = seedHierarchy(true, "MINOR");
        categories.assignWard(null, f.muniId(), f.catId(), f.wardId());

        // Cross-municipality ward mapping rejected
        BusinessException ex = assertThrows(BusinessException.class,
                () -> categories.assignWard(null, f.muniId(), f.catId(), f.otherWardId()));
        assertEquals(HttpStatus.BAD_REQUEST, ex.status());

        var mrList = categories.list(f.muniId(), true, AppLanguage.MR);
        assertTrue(mrList.stream().anyMatch(c -> "पाणी गळती".equals(c.label())));

        categories.deactivate(null, f.muniId(), f.catId());
        assertThrows(BusinessException.class, () -> categories.getRequiredActive(f.muniId(), f.catId()));
    }

    @Test
    void grievanceGuestVsCitizenAndIdempotency() {
        var f = seedHierarchy(true, "MINOR");
        UUID guestId = UUID.randomUUID();
        UUID citizenId = UUID.randomUUID();

        // Guest minor succeeds and is idempotent
        var cmd = new GrievanceService.SubmitCommand(
                f.muniId(), f.wardId(), f.catId(), null, guestId, "GUEST", "hash123",
                "Broken tap", "Tap leaking near Ward 1", "TEXT", AppLanguage.EN,
                "Ward 1 main road", null, null, null, "MINOR", null, null);
        var g1 = grievances.submit(cmd, "idem-1");
        var g2 = grievances.submit(cmd, "idem-1");
        assertEquals(g1.id(), g2.id());
        assertTrue(g1.publicRef().startsWith("JS-"));

        // Guest major rejected
        var majorGuest = new GrievanceService.SubmitCommand(
                f.muniId(), f.wardId(), f.catId(), null, guestId, "GUEST", "hash123",
                "Major burst", "Main pipeline burst", "TEXT", AppLanguage.EN,
                "Ward 1", null, null, null, "MAJOR", null, null);
        BusinessException forbidden = assertThrows(BusinessException.class, () -> grievances.submit(majorGuest, "idem-2"));
        assertEquals(HttpStatus.FORBIDDEN, forbidden.status());

        // Cross-owner access rejected
        assertThrows(BusinessException.class, () -> grievances.getOwned(g1.id(), citizenId));
    }

    @Test
    void conversationIsolationAndDraftConfirmationLifecycle() {
        var f = seedHierarchy(true, "MINOR");
        UUID owner = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();

        var conv = conversations.start(owner, "CITIZEN", f.muniId(), AppLanguage.HI, "GURU_PREPARES");
        var turn = conversations.addUserMessage(conv.id(), owner, "TEXT", "Ward 1 pipe leaking");
        assertFalse(turn.usedManualFallback());
        assertTrue(turn.reply().contains("पुष्टि"));
        assertThrows(BusinessException.class, () -> conversations.getOwned(conv.id(), stranger));

        var manualConv = conversations.start(owner, "CITIZEN", f.muniId(), AppLanguage.EN, "MANUAL");
        var manualTurn = conversations.addUserMessage(manualConv.id(), owner, "TEXT", "Manual entry");
        assertTrue(manualTurn.usedManualFallback());

        // Draft creation, unconfirmed rejection, edit invalidates confirmation, escalation to MAJOR blocks guest
        UUID guestOwner = UUID.randomUUID();
        var draft = drafts.create(guestOwner, "GUEST", f.muniId(), f.wardId(), f.catId(),
                "Small leak", "Minor tap leak", "Ward 1", AppLanguage.EN, true, "MINOR", null);
        assertThrows(BusinessException.class, () -> drafts.submitConfirmed(draft.id(), guestOwner, "GUEST", "d-1"));

        var confirmed = drafts.confirm(draft.id(), guestOwner, 0L);
        assertEquals("CONFIRMED", confirmed.status());

        // Edit after confirmation clears confirmation and escalates to MAJOR
        var edited = drafts.edit(draft.id(), guestOwner, 0L, null, null, "Major flood", null, null, "MAJOR");
        assertEquals("EDITING", edited.status());
        assertNull(edited.confirmedVersion());

        // Stale version confirm rejected
        assertThrows(BusinessException.class, () -> drafts.confirm(draft.id(), guestOwner, 0L));

        // Confirm v1, guest blocked on MAJOR, citizen succeeds
        drafts.confirm(draft.id(), guestOwner, 1L);
        assertThrows(BusinessException.class, () -> drafts.submitConfirmed(draft.id(), guestOwner, "GUEST", "d-2"));
        var submitted = drafts.submitConfirmed(draft.id(), guestOwner, "CITIZEN", "d-3");
        assertEquals("MAJOR", submitted.severity());

        // Post-submission edit preserves publicRef and records history
        drafts.editSubmittedGrievance(submitted.id(), guestOwner, "Updated flood title", "Updated desc");
        var updated = grievances.getOwned(submitted.id(), guestOwner);
        assertEquals(submitted.publicRef(), updated.publicRef());
        assertEquals("PENDING_ROUTING", updated.status());
        assertTrue(grievances.historyActions(submitted.id(), guestOwner).contains("CITIZEN_EDITED"));
    }
}
