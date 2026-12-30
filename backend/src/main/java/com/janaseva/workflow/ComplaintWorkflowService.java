package com.janaseva.workflow;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import com.janaseva.grievance.GrievanceService;
import com.janaseva.queue.QueueService;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 11: Centralized grievance state machine with explicit transitions,
 * queue release, and reopening.
 */
@Service
public class ComplaintWorkflowService {
    public static final Set<String> TERMINAL_OR_RELEASE = Set.of("RESOLVED", "REJECTED", "DUPLICATE", "CANCELLED");

    private static final Map<String, Set<String>> TRANSITIONS = Map.ofEntries(
            Map.entry("DRAFT", Set.of("AWAITING_CONFIRMATION", "CANCELLED")),
            Map.entry("AWAITING_CONFIRMATION", Set.of("AWAITING_AUTHENTICATION", "SUBMITTED", "CANCELLED")),
            Map.entry("AWAITING_AUTHENTICATION", Set.of("SUBMITTED", "CANCELLED")),
            Map.entry("SUBMITTED", Set.of("PENDING_ROUTING", "QUEUED", "DUPLICATE", "CANCELLED")),
            Map.entry("PENDING_ROUTING", Set.of("QUEUED", "ASSIGNED", "DUPLICATE", "REJECTED")),
            Map.entry("QUEUED", Set.of("ASSIGNED", "IN_PROGRESS", "DUPLICATE", "CANCELLED")),
            Map.entry("ASSIGNED",
                    Set.of("IN_PROGRESS", "AWAITING_INFORMATION", "RESOLUTION_PENDING_REVIEW", "DUPLICATE",
                            "REJECTED")),
            Map.entry("IN_PROGRESS",
                    Set.of("AWAITING_INFORMATION", "RESOLUTION_PENDING_REVIEW", "RESOLVED", "REJECTED")),
            Map.entry("AWAITING_INFORMATION", Set.of("IN_PROGRESS", "CANCELLED", "REJECTED")),
            Map.entry("RESOLUTION_PENDING_REVIEW", Set.of("RESOLVED", "IN_PROGRESS", "REJECTED")),
            Map.entry("RESOLVED", Set.of("REOPENED")),
            Map.entry("REOPENED", Set.of("PENDING_ROUTING", "QUEUED", "ASSIGNED", "IN_PROGRESS")),
            Map.entry("REJECTED", Set.of()),
            Map.entry("DUPLICATE", Set.of()),
            Map.entry("CANCELLED", Set.of()));

    private final JdbcTemplate db;
    private final QueueService queues;
    private final GrievanceService grievances;
    private final BusinessAuditService audit;

    public ComplaintWorkflowService(JdbcTemplate db, QueueService queues,
            GrievanceService grievances, BusinessAuditService audit) {
        this.db = db;
        this.queues = queues;
        this.grievances = grievances;
        this.audit = audit;
    }

    @Transactional
    public void transition(UUID grievanceId, UUID actorId, String actorKind, String targetState, String reason) {
        if ("AI".equals(actorKind) && ("RESOLVED".equals(targetState) || "REJECTED".equals(targetState))) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "AI_DECISION_PROHIBITED",
                    "AI cannot resolve or reject complaints");
        }
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "TRANSITION_REASON_REQUIRED", "Reason is mandatory");
        }
        var rows = db.query("select status, version from foundation.grievances where id = ?",
                (rs, n) -> new Object[] { rs.getString(1), rs.getLong(2) }, grievanceId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GRIEVANCE_NOT_FOUND", "Grievance not found");
        }
        String current = (String) rows.getFirst()[0];
        long version = (long) rows.getFirst()[1];
        if (!TRANSITIONS.getOrDefault(current, Set.of()).contains(targetState)) {
            throw new BusinessException(HttpStatus.CONFLICT, "INVALID_STATE_TRANSITION",
                    "Transition not permitted: " + current + " -> " + targetState);
        }
        int updated = db.update("""
                update foundation.grievances set status = ?, version = version + 1, updated_at = now()
                where id = ? and version = ?
                """, targetState, grievanceId, version);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "CONCURRENT_TRANSITION", "Concurrent status update");
        }
        if (TERMINAL_OR_RELEASE.contains(targetState)) {
            queues.releaseIfActive(grievanceId, actorId, reason.strip());
        }
        grievances.recordHistory(grievanceId, actorId, actorKind, "STATE_CHANGE", current, targetState, reason.strip());
        audit.record(actorId, ("OFFICER".equals(actorKind) || "CITIZEN".equals(actorKind)) ? "HUMAN" : actorKind,
                "STATUS_" + targetState, "GRIEVANCE", grievanceId, reason.strip());
    }
}
