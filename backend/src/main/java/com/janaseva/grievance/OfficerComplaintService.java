package com.janaseva.grievance;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 10: Scoped officer complaint access, assignment, and internal vs citizen-visible notes.
 */
@Service
public class OfficerComplaintService {
    private final JdbcTemplate db;
    private final GrievanceService grievances;
    private final BusinessAuditService audit;

    public OfficerComplaintService(JdbcTemplate db, GrievanceService grievances, BusinessAuditService audit) {
        this.db = db;
        this.grievances = grievances;
        this.audit = audit;
    }

    public List<UUID> listScoped(UUID officerUserId, UUID assignmentId) {
        var scopes = db.query("""
            select a.municipality_id, a.department_id, a.section_id
            from foundation.officer_assignments a
            join foundation.officer_profiles o on o.id = a.officer_id
            where a.id = ? and o.user_id = ?
            """, (rs, n) -> new UUID[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)
            }, assignmentId, officerUserId);
        if (scopes.isEmpty()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORGED_ASSIGNMENT", "Officer does not hold assignment");
        }
        UUID muni = scopes.getFirst()[0];
        UUID dept = scopes.getFirst()[1];
        return db.queryForList("""
            select id from foundation.grievances
            where municipality_id = ? and department_id = ? and soft_deleted = false
            order by created_at desc limit 100
            """, UUID.class, muni, dept);
    }

    @Transactional
    public void acceptAndAssign(UUID grievanceId, UUID officerUserId, UUID assignmentId) {
        var officerRows = db.query("""
            select o.id, a.municipality_id, a.department_id
            from foundation.officer_assignments a
            join foundation.officer_profiles o on o.id = a.officer_id
            where a.id = ? and o.user_id = ?
            """, (rs, n) -> new UUID[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class)
            }, assignmentId, officerUserId);
        if (officerRows.isEmpty()) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORGED_ASSIGNMENT", "Invalid officer assignment");
        }
        UUID officerProfileId = officerRows.getFirst()[0];
        UUID muni = officerRows.getFirst()[1];
        UUID dept = officerRows.getFirst()[2];

        int updated = db.update("""
            update foundation.grievances
            set assigned_officer_id = ?, status = 'ASSIGNED', version = version + 1, updated_at = now()
            where id = ? and municipality_id = ? and department_id = ? and soft_deleted = false
            """, officerProfileId, grievanceId, muni, dept);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "CROSS_SCOPE_ACCESS",
                    "Grievance not found in officer jurisdiction");
        }
        grievances.recordHistory(grievanceId, officerUserId, "OFFICER", "ASSIGNED",
                null, "ASSIGNED", "Accepted by officer");
        audit.record(officerUserId, "HUMAN", "OFFICER_ASSIGNED", "GRIEVANCE", grievanceId, assignmentId.toString());
    }

    @Transactional
    public void addNote(UUID grievanceId, UUID officerUserId, UUID assignmentId, String visibility, String content) {
        if (!"INTERNAL".equals(visibility) && !"CITIZEN_VISIBLE".equals(visibility)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_VISIBILITY", "Invalid note visibility");
        }
        if (!listScoped(officerUserId, assignmentId).contains(grievanceId)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "CROSS_SCOPE_ACCESS", "Grievance outside officer scope");
        }
        db.update("""
            insert into foundation.grievance_notes(grievance_id, author_id, visibility, content)
            values (?, ?, ?, ?)
            """, grievanceId, officerUserId, visibility, content);
    }

    public List<String> citizenVisibleNotes(UUID grievanceId, UUID ownerId) {
        grievances.getOwned(grievanceId, ownerId);
        return db.queryForList("""
            select content from foundation.grievance_notes
            where grievance_id = ? and visibility = 'CITIZEN_VISIBLE'
            order by created_at asc
            """, String.class, grievanceId);
    }
}
