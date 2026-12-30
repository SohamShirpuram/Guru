package com.janaseva.grievance;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.category.CategoryService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import com.janaseva.common.OutboxService;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Year;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 3: Pipeline A citizen and eligible-guest grievance intake & ownership service.
 */
@Service
public class GrievanceService {
    public record SubmitCommand(
            UUID municipalityId, UUID wardId, UUID categoryId, UUID subcategoryId,
            UUID ownerId, String ownerKind, String guestTokenHash,
            String title, String description, String intakeChannel, AppLanguage language,
            String locationText, Double latitude, Double longitude, String evidenceRefs,
            String severity, UUID confirmedDraftId, Long confirmedDraftVersion) {}

    public record GrievanceSummary(
            UUID id, String publicRef, UUID municipalityId, UUID wardId, UUID categoryId,
            UUID ownerId, String ownerKind, String title, String severity, String status,
            UUID departmentId, UUID sectionId, long version) {}

    private final JdbcTemplate db;
    private final CategoryService categories;
    private final IdempotencyService idempotency;
    private final OutboxService outbox;
    private final BusinessAuditService audit;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public GrievanceService(JdbcTemplate db, CategoryService categories, IdempotencyService idempotency,
                            OutboxService outbox, BusinessAuditService audit, Clock clock) {
        this.db = db;
        this.categories = categories;
        this.idempotency = idempotency;
        this.outbox = outbox;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public GrievanceSummary submit(SubmitCommand cmd, String idempotencyKey) {
        String payloadKey = cmd.municipalityId() + "|" + cmd.wardId() + "|" + cmd.categoryId() + "|" + cmd.title() + "|" + cmd.description();
        var cached = idempotency.findExisting(cmd.ownerId(), "SUBMIT_GRIEVANCE", idempotencyKey, payloadKey);
        if (cached.isPresent()) {
            UUID existingId = UUID.fromString(cached.get().body());
            return getOwned(existingId, cmd.ownerId());
        }

        var cat = categories.getRequiredActive(cmd.municipalityId(), cmd.categoryId());
        String effectiveSeverity = (cmd.severity() == null || cmd.severity().isBlank()) ? cat.defaultSeverity() : cmd.severity();
        if ("GUEST".equals(cmd.ownerKind())) {
            if (!cat.guestEligible() || !"MINOR".equals(effectiveSeverity)) {
                throw new BusinessException(HttpStatus.FORBIDDEN, "LOGIN_REQUIRED_FOR_MAJOR",
                        "Registered citizen authentication is required for this complaint");
            }
        } else if (!"CITIZEN".equals(cmd.ownerKind())) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_OWNER_KIND", "Invalid ownerKind");
        }

        UUID id = UUID.randomUUID();
        String publicRef = generatePublicRef();
        try {
            db.update("""
                insert into foundation.grievances(
                    id, public_ref, municipality_id, ward_id, category_id, subcategory_id,
                    owner_id, owner_kind, guest_token_hash, title, description, intake_channel,
                    language, location_text, latitude, longitude, evidence_refs, severity,
                    status, department_id, section_id, confirmed_draft_id, confirmed_draft_version)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'SUBMITTED', ?, ?, ?, ?)
                """,
                    id, publicRef, cmd.municipalityId(), cmd.wardId(), cmd.categoryId(), cmd.subcategoryId(),
                    cmd.ownerId(), cmd.ownerKind(), cmd.guestTokenHash(), cmd.title(), cmd.description(),
                    cmd.intakeChannel(), cmd.language().name(), cmd.locationText(), cmd.latitude(), cmd.longitude(),
                    cmd.evidenceRefs() == null ? "[]" : cmd.evidenceRefs(), effectiveSeverity,
                    cat.defaultDepartmentId(), cat.defaultSectionId(),
                    cmd.confirmedDraftId(), cmd.confirmedDraftVersion());
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_GRIEVANCE_REFERENCE",
                    "Invalid ward, category, or municipality reference");
        }

        recordHistory(id, cmd.ownerId(), cmd.ownerKind(), "SUBMITTED", null, "SUBMITTED", "Initial submission");
        outbox.enqueue("GRIEVANCE", id, "GRIEVANCE_SUBMITTED", "{\"publicRef\":\"" + publicRef + "\"}");
        audit.record(cmd.ownerId(), "GUEST".equals(cmd.ownerKind()) ? "GUEST" : "HUMAN",
                "GRIEVANCE_SUBMITTED", "GRIEVANCE", id, publicRef);
        idempotency.save(cmd.ownerId(), "SUBMIT_GRIEVANCE", idempotencyKey, payloadKey, 201, id.toString());

        return getOwned(id, cmd.ownerId());
    }

    public GrievanceSummary getOwned(UUID grievanceId, UUID ownerId) {
        var rows = db.query("""
            select id, public_ref, municipality_id, ward_id, category_id, owner_id, owner_kind,
                   title, severity, status, department_id, section_id, version
            from foundation.grievances
            where id = ? and owner_id = ? and soft_deleted = false
            """, (rs, n) -> new GrievanceSummary(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                rs.getString(7), rs.getString(8), rs.getString(9), rs.getString(10),
                rs.getObject(11, UUID.class), rs.getObject(12, UUID.class), rs.getLong(13)),
                grievanceId, ownerId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GRIEVANCE_NOT_FOUND", "Grievance not found");
        }
        return rows.getFirst();
    }

    public List<String> historyActions(UUID grievanceId, UUID ownerId) {
        getOwned(grievanceId, ownerId);
        return db.queryForList("""
            select action from foundation.grievance_history where grievance_id = ? order by occurred_at asc
            """, String.class, grievanceId);
    }

    @Transactional
    public void recordHistory(UUID grievanceId, UUID actorId, String actorKind, String action,
                              String prevStatus, String newStatus, String reason) {
        UUID corr;
        try { corr = UUID.fromString(Objects.toString(MDC.get("correlation"), "")); }
        catch (IllegalArgumentException ex) { corr = UUID.randomUUID(); }
        db.update("""
            insert into foundation.grievance_history(
                grievance_id, actor_id, actor_kind, action, previous_status, new_status, reason, correlation_id)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, grievanceId, actorId, actorKind, action, prevStatus, newStatus, reason, corr);
    }

    private String generatePublicRef() {
        byte[] buf = new byte[4];
        random.nextBytes(buf);
        int num = ((buf[0] & 0x7F) << 24) | ((buf[1] & 0xFF) << 16) | ((buf[2] & 0xFF) << 8) | (buf[3] & 0xFF);
        return String.format("JS-%d-%08d", Year.now(clock).getValue(), num % 100_000_000);
    }
}
