package com.janaseva.draft;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.AppLanguage;
import com.janaseva.common.BusinessException;
import com.janaseva.grievance.GrievanceService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 5: Complaint draft versioning, explicit citizen confirmation, and idempotent submission.
 */
@Service
public class DraftService {
    public record DraftView(UUID id, UUID ownerId, String ownerKind, UUID municipalityId, UUID wardId,
                            UUID categoryId, String title, String description, String locationText,
                            AppLanguage language, boolean aiSuggested, String severity, long version,
                            String status, Long confirmedVersion, UUID submittedGrievanceId, Instant expiresAt) {}

    private final JdbcTemplate db;
    private final GrievanceService grievances;
    private final BusinessAuditService audit;
    private final Clock clock;

    public DraftService(JdbcTemplate db, GrievanceService grievances, BusinessAuditService audit, Clock clock) {
        this.db = db;
        this.grievances = grievances;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public DraftView create(UUID ownerId, String ownerKind, UUID municipalityId, UUID wardId, UUID categoryId,
                            String title, String description, String locationText, AppLanguage lang,
                            boolean aiSuggested, String severity, UUID conversationId) {
        UUID id = UUID.randomUUID();
        Instant expires = clock.instant().plusSeconds(86_400);
        db.update("""
            insert into foundation.complaint_drafts(
                id, owner_id, owner_kind, conversation_id, municipality_id, ward_id, category_id,
                title, description, location_text, language, ai_suggested, severity, expires_at)
            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """, id, ownerId, ownerKind, conversationId, municipalityId, wardId, categoryId,
                title, description, locationText, lang.name(), aiSuggested,
                severity == null ? "MINOR" : severity, Timestamp.from(expires));
        return getOwned(id, ownerId);
    }

    @Transactional
    public DraftView edit(UUID draftId, UUID ownerId, long expectedVersion, UUID wardId, UUID categoryId,
                          String title, String description, String locationText, String severity) {
        // Editing a confirmed draft clears confirmation so the citizen must re-confirm the new version.
        int updated = db.update("""
            update foundation.complaint_drafts
            set ward_id = coalesce(?, ward_id),
                category_id = coalesce(?, category_id),
                title = coalesce(?, title),
                description = coalesce(?, description),
                location_text = coalesce(?, location_text),
                severity = coalesce(?, severity),
                version = version + 1,
                status = 'EDITING',
                confirmed_version = null,
                confirmed_at = null,
                updated_at = now()
            where id = ? and owner_id = ? and version = ? and status in ('EDITING','CONFIRMED')
            """, wardId, categoryId, title, description, locationText, severity, draftId, ownerId, expectedVersion);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "DRAFT_VERSION_CONFLICT",
                    "Draft not found, already submitted, or version mismatch");
        }
        return getOwned(draftId, ownerId);
    }

    @Transactional
    public DraftView confirm(UUID draftId, UUID ownerId, long expectedVersion) {
        var draft = getOwned(draftId, ownerId);
        if (!clock.instant().isBefore(draft.expiresAt())) {
            throw new BusinessException(HttpStatus.GONE, "DRAFT_EXPIRED", "Draft has expired");
        }
        int updated = db.update("""
            update foundation.complaint_drafts
            set status = 'CONFIRMED', confirmed_version = version, confirmed_at = ?, updated_at = now()
            where id = ? and owner_id = ? and version = ? and status in ('EDITING','CONFIRMED')
            """, Timestamp.from(clock.instant()), draftId, ownerId, expectedVersion);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "STALE_CONFIRMATION",
                    "Draft modified since last view; review and confirm latest version");
        }
        audit.record(ownerId, "GUEST".equals(draft.ownerKind()) ? "GUEST" : "HUMAN",
                "DRAFT_CONFIRMED", "DRAFT", draftId, "v" + expectedVersion);
        return getOwned(draftId, ownerId);
    }

    @Transactional
    public GrievanceService.GrievanceSummary submitConfirmed(
            UUID draftId, UUID ownerId, String effectiveOwnerKind, String idempotencyKey) {
        var draft = getOwned(draftId, ownerId);
        if (!"CONFIRMED".equals(draft.status()) || draft.confirmedVersion() == null
                || draft.confirmedVersion() != draft.version()) {
            throw new BusinessException(HttpStatus.CONFLICT, "CONFIRMATION_REQUIRED",
                    "Explicit citizen confirmation of the current draft version is required");
        }
        if (draft.wardId() == null || draft.categoryId() == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INCOMPLETE_DRAFT", "Ward and category are required");
        }
        var summary = grievances.submit(new GrievanceService.SubmitCommand(
                draft.municipalityId(), draft.wardId(), draft.categoryId(), null,
                ownerId, effectiveOwnerKind, null, draft.title(), draft.description(),
                draft.aiSuggested() ? "GURU_CHAT" : "MANUAL", draft.language(),
                draft.locationText(), null, null, "[]", draft.severity(),
                draft.id(), draft.confirmedVersion()), idempotencyKey);

        db.update("""
            update foundation.complaint_drafts
            set status = 'SUBMITTED', submitted_grievance_id = ?, updated_at = now()
            where id = ? and owner_id = ?
            """, summary.id(), draftId, ownerId);
        return summary;
    }

    @Transactional
    public void editSubmittedGrievance(UUID grievanceId, UUID ownerId, String newTitle, String newDescription) {
        var g = grievances.getOwned(grievanceId, ownerId);
        if ("RESOLVED".equals(g.status()) || "REJECTED".equals(g.status()) || "CANCELLED".equals(g.status())) {
            throw new BusinessException(HttpStatus.CONFLICT, "EDIT_NOT_PERMITTED",
                    "Resolved or terminal complaints cannot be edited");
        }
        db.update("""
            update foundation.grievances
            set title = ?, description = ?, status = 'PENDING_ROUTING', version = version + 1, updated_at = now()
            where id = ? and owner_id = ? and version = ?
            """, newTitle, newDescription, grievanceId, ownerId, g.version());
        grievances.recordHistory(grievanceId, ownerId, "CITIZEN", "CITIZEN_EDITED",
                g.status(), "PENDING_ROUTING", "Re-routed after citizen edit");
        audit.record(ownerId, "HUMAN", "GRIEVANCE_EDITED", "GRIEVANCE", grievanceId, g.publicRef());
    }

    public DraftView getOwned(UUID draftId, UUID ownerId) {
        var rows = db.query("""
            select id, owner_id, owner_kind, municipality_id, ward_id, category_id, title, description,
                   location_text, language, ai_suggested, severity, version, status, confirmed_version,
                   submitted_grievance_id, expires_at
            from foundation.complaint_drafts where id = ? and owner_id = ?
            """, (rs, n) -> new DraftView(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getObject(4, UUID.class), rs.getObject(5, UUID.class), rs.getObject(6, UUID.class),
                rs.getString(7), rs.getString(8), rs.getString(9), AppLanguage.valueOf(rs.getString(10)),
                rs.getBoolean(11), rs.getString(12), rs.getLong(13), rs.getString(14),
                rs.getObject(15, Long.class), rs.getObject(16, UUID.class), rs.getTimestamp(17).toInstant()),
                draftId, ownerId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "DRAFT_NOT_FOUND", "Draft not found");
        }
        return rows.getFirst();
    }
}
