package com.janaseva.severity;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import com.janaseva.common.OutboxService;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 6: Severity validation, priority calculation, safety floor, and officer override.
 */
@Service
public class SeverityService {
    public record Assessment(String severity, int priorityScore, boolean sensitiveFlag, boolean criticalEscalated) {}

    private static final List<String> SAFETY_KEYWORDS = List.of("electric shock", "collapse", "gas leak", "sewage overflow", "fire");
    private final JdbcTemplate db;
    private final OutboxService outbox;
    private final BusinessAuditService audit;

    public SeverityService(JdbcTemplate db, OutboxService outbox, BusinessAuditService audit) {
        this.db = db;
        this.outbox = outbox;
        this.audit = audit;
    }

    public Assessment assess(UUID grievanceId, String description, String categoryDefaultSeverity, String aiRecommendedSeverity) {
        boolean safetyHit = description != null && SAFETY_KEYWORDS.stream().anyMatch(k -> description.toLowerCase().contains(k));
        String effective = categoryDefaultSeverity;
        if (aiRecommendedSeverity != null && rank(aiRecommendedSeverity) > rank(effective)) {
            effective = aiRecommendedSeverity;
        }
        // AI cannot downgrade a safety-flagged complaint below MAJOR without human review.
        if (safetyHit && rank(effective) < rank("MAJOR")) {
            effective = "MAJOR";
        }
        boolean escalated = "CRITICAL".equals(effective);
        int score = priorityScore(effective, safetyHit);
        db.update("""
            insert into foundation.severity_history(
                grievance_id, previous_severity, new_severity, priority_score, source, reason, sensitive_flag, critical_escalated)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, grievanceId, categoryDefaultSeverity, effective, score,
                aiRecommendedSeverity != null ? "AI_RECOMMENDED" : "POLICY",
                safetyHit ? "Safety policy floor applied" : "Category/policy baseline",
                safetyHit, escalated);
        if (escalated) {
            outbox.enqueue("GRIEVANCE", grievanceId, "CRITICAL_ESCALATION", "{\"severity\":\"CRITICAL\"}");
        }
        return new Assessment(effective, score, safetyHit, escalated);
    }

    @Transactional
    public Assessment overrideSeverity(UUID grievanceId, UUID officerId, String newSeverity, String reason, boolean sensitiveFlag) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "OVERRIDE_REASON_REQUIRED", "Override reason is mandatory");
        }
        if (rank(newSeverity) < 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_SEVERITY", "Unsupported severity level");
        }
        String current = db.queryForObject("select severity from foundation.grievances where id = ?", String.class, grievanceId);
        int updated = db.update("update foundation.grievances set severity = ?, version = version + 1, updated_at = now() where id = ?",
                newSeverity, grievanceId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "GRIEVANCE_NOT_FOUND", "Grievance not found");
        }
        boolean escalated = "CRITICAL".equals(newSeverity);
        int score = priorityScore(newSeverity, sensitiveFlag);
        db.update("""
            insert into foundation.severity_history(
                grievance_id, previous_severity, new_severity, priority_score, source, actor_id, reason, sensitive_flag, critical_escalated)
            values (?, ?, ?, ?, 'OFFICER_OVERRIDE', ?, ?, ?, ?)
            """, grievanceId, current, newSeverity, score, officerId, reason.strip(), sensitiveFlag, escalated);
        audit.record(officerId, "HUMAN", "SEVERITY_OVERRIDDEN", "GRIEVANCE", grievanceId, newSeverity + ": " + reason.strip());
        return new Assessment(newSeverity, score, sensitiveFlag, escalated);
    }

    private static int rank(String sev) {
        return switch (sev) {
            case "MINOR" -> 1;
            case "MODERATE" -> 2;
            case "MAJOR" -> 3;
            case "CRITICAL" -> 4;
            default -> -1;
        };
    }

    private static int priorityScore(String sev, boolean safetyHit) {
        int base = switch (sev) {
            case "MINOR" -> 10;
            case "MODERATE" -> 40;
            case "MAJOR" -> 70;
            case "CRITICAL" -> 100;
            default -> 0;
        };
        return base + (safetyHit ? 15 : 0);
    }
}
