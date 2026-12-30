package com.janaseva.application;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Year;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 13: Pipeline B Municipal Application Management (authenticated citizens only; no guest access).
 */
@Service
public class ApplicationService {
    public record ApplicationView(UUID id, String publicRef, UUID municipalityId, UUID serviceTypeId,
                                  UUID applicantId, UUID departmentId, String status, long version) {}

    private final JdbcTemplate db;
    private final IdempotencyService idempotency;
    private final BusinessAuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public ApplicationService(JdbcTemplate db, IdempotencyService idempotency, BusinessAuditService audit, Clock clock) {
        this.db = db;
        this.idempotency = idempotency;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public UUID registerServiceType(UUID municipalityId, String code, String nameEn, String nameMr, String nameHi,
                                    UUID departmentId, String requiredDocsCsv) {
        UUID id = UUID.randomUUID();
        db.update("""
            insert into foundation.application_service_types(
                id, municipality_id, code, name_en, name_mr, name_hi, department_id, required_document_types)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, id, municipalityId, code, nameEn, nameMr, nameHi, departmentId, requiredDocsCsv);
        return id;
    }

    @Transactional
    public ApplicationView createDraft(UUID applicantId, String actorKind, UUID municipalityId, UUID serviceTypeId, String formData) {
        if ("GUEST".equals(actorKind)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "GUEST_PROHIBITED",
                    "Authenticated citizen login is required for municipal applications");
        }
        var svcRows = db.query("""
            select department_id, active from foundation.application_service_types
            where id = ? and municipality_id = ?
            """, (rs, n) -> new Object[] { rs.getObject(1, UUID.class), rs.getBoolean(2) }, serviceTypeId, municipalityId);
        if (svcRows.isEmpty() || !((boolean) svcRows.getFirst()[1])) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SERVICE_TYPE", "Service type inactive or missing");
        }
        UUID deptId = (UUID) svcRows.getFirst()[0];
        UUID id = UUID.randomUUID();
        String ref = generateRef();
        db.update("""
            insert into foundation.municipal_applications(
                id, public_ref, municipality_id, service_type_id, applicant_id, department_id, form_data, status)
            values (?, ?, ?, ?, ?, ?, ?, 'DRAFT')
            """, id, ref, municipalityId, serviceTypeId, applicantId, deptId, formData == null ? "{}" : formData);
        recordHistory(id, applicantId, "DRAFT_CREATED", null, "DRAFT", "Created");
        return getOwned(id, applicantId);
    }

    @Transactional
    public ApplicationView confirmAndSubmit(UUID applicationId, UUID applicantId, String idempotencyKey) {
        var cached = idempotency.findExisting(applicantId, "SUBMIT_APP", idempotencyKey, applicationId.toString());
        if (cached.isPresent()) return getOwned(applicationId, applicantId);

        int updated = db.update("""
            update foundation.municipal_applications
            set status = 'SUBMITTED', submitted_at = now(), version = version + 1, updated_at = now()
            where id = ? and applicant_id = ? and status in ('DRAFT','CONFIRMED')
            """, applicationId, applicantId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "APP_SUBMIT_FAILED", "Application not found or already submitted");
        }
        recordHistory(applicationId, applicantId, "SUBMITTED", "DRAFT", "SUBMITTED", "Citizen confirmed and submitted");
        audit.record(applicantId, "HUMAN", "APPLICATION_SUBMITTED", "APPLICATION", applicationId, "Submitted");
        idempotency.save(applicantId, "SUBMIT_APP", idempotencyKey, applicationId.toString(), 200, applicationId.toString());
        return getOwned(applicationId, applicantId);
    }

    @Transactional
    public void decide(UUID applicationId, UUID officerId, String actorKind, String decision, String reason) {
        if ("AI".equals(actorKind)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AI_DECISION_PROHIBITED", "AI cannot approve or reject applications");
        }
        if (!"APPROVED".equals(decision) && !"REJECTED".equals(decision)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_DECISION", "Must be APPROVED or REJECTED");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "DECISION_REASON_REQUIRED", "Decision reason is mandatory");
        }
        int updated = db.update("""
            update foundation.municipal_applications
            set status = ?, decision_reason = ?, decided_by = ?, decided_at = now(), version = version + 1, updated_at = now()
            where id = ? and status in ('SUBMITTED','UNDER_REVIEW','AWAITING_DOCUMENTS')
            """, decision, reason.strip(), officerId, applicationId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "APP_DECISION_CONFLICT", "Application not in reviewable state");
        }
        recordHistory(applicationId, officerId, decision, null, decision, reason.strip());
        audit.record(officerId, "HUMAN", "APPLICATION_" + decision, "APPLICATION", applicationId, reason.strip());
    }

    public ApplicationView getOwned(UUID applicationId, UUID applicantId) {
        var rows = db.query("""
            select id, public_ref, municipality_id, service_type_id, applicant_id, department_id, status, version
            from foundation.municipal_applications where id = ? and applicant_id = ?
            """, (rs, n) -> new ApplicationView(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                rs.getString(7), rs.getLong(8)), applicationId, applicantId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "APPLICATION_NOT_FOUND", "Application not found");
        }
        return rows.getFirst();
    }

    private void recordHistory(UUID appId, UUID actorId, String action, String prev, String next, String reason) {
        db.update("""
            insert into foundation.application_history(application_id, actor_id, action, previous_status, new_status, reason)
            values (?, ?, ?, ?, ?, ?)
            """, appId, actorId, action, prev, next, reason);
    }

    private String generateRef() {
        byte[] buf = new byte[4];
        random.nextBytes(buf);
        int num = ((buf[0] & 0x7F) << 24) | ((buf[1] & 0xFF) << 16) | ((buf[2] & 0xFF) << 8) | (buf[3] & 0xFF);
        return String.format("JS-APP-%d-%08d", Year.now(clock).getValue(), num % 100_000_000);
    }
}
