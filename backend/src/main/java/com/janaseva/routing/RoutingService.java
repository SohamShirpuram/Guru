package com.janaseva.routing;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 7: Deterministic municipal department/section routing with AI validation & reassignment.
 */
@Service
public class RoutingService {
    public record RouteDecision(UUID departmentId, UUID sectionId, String source, boolean pendingReview) {}

    private final JdbcTemplate db;
    private final BusinessAuditService audit;

    public RoutingService(JdbcTemplate db, BusinessAuditService audit) {
        this.db = db;
        this.audit = audit;
    }

    @Transactional
    public RouteDecision route(UUID grievanceId, UUID aiRecommendedDeptId) {
        var rows = db.query("""
            select g.municipality_id, c.default_department_id, c.default_section_id
            from foundation.grievances g
            join foundation.complaint_categories c on c.id = g.category_id
            where g.id = ?
            """, (rs, n) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class) },
                grievanceId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GRIEVANCE_NOT_FOUND", "Grievance not found");
        }
        UUID muniId = rows.getFirst()[0];
        UUID targetDept = rows.getFirst()[1];
        UUID targetSec = rows.getFirst()[2];
        String source = "DETERMINISTIC";

        if (aiRecommendedDeptId != null) {
            Integer validAi = db.queryForObject("""
                select count(*) from foundation.departments where id = ? and municipality_id = ?
                """, Integer.class, aiRecommendedDeptId, muniId);
            if (validAi != null && validAi == 1) {
                targetDept = aiRecommendedDeptId;
                targetSec = null;
                source = "AI_VALIDATED";
            } else {
                // Reject cross-municipality/invalid AI recommendation and fall back to category default
                source = "DETERMINISTIC";
            }
        }

        db.update("""
            update foundation.grievances
            set department_id = ?, section_id = ?, status = 'PENDING_ROUTING', version = version + 1, updated_at = now()
            where id = ?
            """, targetDept, targetSec, grievanceId);
        db.update("""
            insert into foundation.routing_history(
                grievance_id, to_department_id, to_section_id, routing_source, reason)
            values (?, ?, ?, ?, ?)
            """, grievanceId, targetDept, targetSec, source, "Initial routing");
        return new RouteDecision(targetDept, targetSec, source, false);
    }

    @Transactional
    public void reassign(UUID grievanceId, UUID actorId, UUID newDeptId, UUID newSectionId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "REASSIGN_REASON_REQUIRED", "Reassignment reason is mandatory");
        }
        var gRows = db.query("""
            select municipality_id, department_id from foundation.grievances where id = ?
            """, (rs, n) -> new UUID[] { rs.getObject(1, UUID.class), rs.getObject(2, UUID.class) }, grievanceId);
        if (gRows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GRIEVANCE_NOT_FOUND", "Grievance not found");
        }
        UUID muniId = gRows.getFirst()[0];
        UUID prevDept = gRows.getFirst()[1];

        Integer deptOk = db.queryForObject("""
            select count(*) from foundation.departments where id = ? and municipality_id = ?
            """, Integer.class, newDeptId, muniId);
        if (deptOk == null || deptOk == 0) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "CROSS_JURISDICTION_ROUTING",
                    "Target department does not belong to grievance municipality");
        }
        if (newSectionId != null) {
            Integer secOk = db.queryForObject("""
                select count(*) from foundation.sub_departments where id = ? and department_id = ?
                """, Integer.class, newSectionId, newDeptId);
            if (secOk == null || secOk == 0) {
                throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SECTION",
                        "Section does not belong to target department");
            }
        }

        db.update("""
            update foundation.grievances
            set department_id = ?, section_id = ?, version = version + 1, updated_at = now()
            where id = ?
            """, newDeptId, newSectionId, grievanceId);
        db.update("""
            insert into foundation.routing_history(
                grievance_id, from_department_id, to_department_id, to_section_id, routing_source, actor_id, reason)
            values (?, ?, ?, ?, 'REASSIGNMENT', ?, ?)
            """, grievanceId, prevDept, newDeptId, newSectionId, actorId, reason.strip());
        audit.record(actorId, "HUMAN", "GRIEVANCE_REASSIGNED", "GRIEVANCE", grievanceId, reason.strip());
    }
}
