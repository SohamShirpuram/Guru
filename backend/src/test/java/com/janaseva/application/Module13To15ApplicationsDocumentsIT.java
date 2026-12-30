package com.janaseva.application;

import com.janaseva.common.BusinessException;
import com.janaseva.document.DocumentService;
import com.janaseva.verification.DocumentVerificationService;
import java.nio.charset.StandardCharsets;
import java.util.List;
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
class Module13To15ApplicationsDocumentsIT {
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
    @Autowired ApplicationService apps;
    @Autowired DocumentService docs;
    @Autowired DocumentVerificationService verifications;

    @Test
    void pipelineBApplicationsDocumentSecurityAndVerification() {
        UUID muni = UUID.randomUUID();
        UUID dept = UUID.randomUUID();
        UUID citizen = UUID.randomUUID();
        UUID stranger = UUID.randomUUID();
        UUID officer = UUID.randomUUID();

        jdbc.update("insert into foundation.municipalities(id, code, name) values (?, ?, ?)", muni, "M-" + muni.toString().substring(0, 6).toUpperCase(), "Nanded");
        jdbc.update("insert into foundation.departments(id, municipality_id, code, name) values (?, ?, ?, ?)", dept, muni, "D-" + dept.toString().substring(0, 6).toUpperCase(), "Birth & Death");

        UUID svcId = apps.registerServiceType(muni, "BIRTH_CERT_" + muni.toString().substring(0, 4).toUpperCase(),
                "Birth Certificate", "à¤œà¤¨à¥à¤® à¤ªà¥à¤°à¤®à¤¾à¤£à¤ªà¤¤à¥à¤°", "à¤œà¤¨à¥à¤® à¤ªà¥à¤°à¤®à¤¾à¤£ à¤ªà¤¤à¥à¤°", dept, "HOSPITAL_SLIP,ID_PROOF");

        // Guest blocked from Pipeline B
        BusinessException guestDenied = assertThrows(BusinessException.class,
                () -> apps.createDraft(citizen, "GUEST", muni, svcId, "{}"));
        assertEquals(HttpStatus.FORBIDDEN, guestDenied.status());

        var app = apps.createDraft(citizen, "CITIZEN", muni, svcId, "{\"childName\":\"Aarav\"}");
        var submitted = apps.confirmAndSubmit(app.id(), citizen, "app-1");
        assertEquals("SUBMITTED", submitted.status());
        assertTrue(submitted.publicRef().startsWith("JS-APP-"));

        // Missing docs detected
        assertEquals(List.of("HOSPITAL_SLIP", "ID_PROOF"), verifications.missingDocuments(app.id()));

        // Path traversal, executable, and mismatched signature rejected
        byte[] pdfBytes = "%PDF-1.4\n%synthetic".getBytes(StandardCharsets.UTF_8);
        assertThrows(BusinessException.class, () -> docs.upload(citizen, "APPLICATION", app.id(),
                "HOSPITAL_SLIP", "../../etc/passwd", "application/pdf", pdfBytes, DocumentService.ScanStatus.CLEAN));
        assertThrows(BusinessException.class, () -> docs.upload(citizen, "APPLICATION", app.id(),
                "HOSPITAL_SLIP", "evil.exe", "application/pdf", "MZ\u0090\u0000".getBytes(StandardCharsets.ISO_8859_1), DocumentService.ScanStatus.CLEAN));
        assertThrows(BusinessException.class, () -> docs.upload(citizen, "APPLICATION", app.id(),
                "HOSPITAL_SLIP", "fake.png", "image/png", pdfBytes, DocumentService.ScanStatus.CLEAN));

        // Valid upload + owner download + stranger blocked
        var uploaded = docs.upload(citizen, "APPLICATION", app.id(),
                "HOSPITAL_SLIP", "slip.pdf", "application/pdf", pdfBytes, DocumentService.ScanStatus.CLEAN);
        assertArrayEquals(pdfBytes, docs.download(uploaded.id(), citizen, false));
        assertThrows(BusinessException.class, () -> docs.download(uploaded.id(), stranger, false));

        // OCR recommendation recorded; AI cannot approve; human officer approves
        UUID verId = verifications.recordAiOcrAssessment(uploaded.id(), app.id(), "{\"ok\":true}", true, "RECOMMEND_APPROVE");
        BusinessException aiDenied = assertThrows(BusinessException.class,
                () -> verifications.humanDecision(verId, UUID.randomUUID(), "AI", "APPROVED", "Auto"));
        assertEquals(HttpStatus.FORBIDDEN, aiDenied.status());

        verifications.humanDecision(verId, officer, "HUMAN", "APPROVED", "Verified against hospital slip");
        assertEquals(List.of("ID_PROOF"), verifications.missingDocuments(app.id()));

        // AI cannot approve application; officer approves with reason
        assertThrows(BusinessException.class, () -> apps.decide(app.id(), UUID.randomUUID(), "AI", "APPROVED", "Auto"));
        apps.decide(app.id(), officer, "HUMAN", "APPROVED", "All checks passed");
        assertEquals("APPROVED", apps.getOwned(app.id(), citizen).status());
    }
}
