package com.janaseva.audit;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Append-only durable business audit event logger.
 */
@Service
public class BusinessAuditService {
    private final JdbcTemplate db;
    private final Clock clock;

    public BusinessAuditService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(UUID actorId, String actorKind, String action, String resourceType, UUID resourceId, String reason) {
        UUID correlation;
        try {
            correlation = UUID.fromString(Objects.toString(MDC.get("correlation"), ""));
        } catch (IllegalArgumentException invalid) {
            correlation = UUID.randomUUID();
        }
        db.update("""
            insert into foundation.business_audit_events(
                actor_id, actor_kind, action, resource_type, resource_id, reason, correlation_id, occurred_at)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """,
                actorId,
                actorKind,
                action,
                resourceType,
                resourceId,
                reason == null ? null : reason.substring(0, Math.min(256, reason.length())),
                correlation,
                Timestamp.from(clock.instant()));
    }
}
