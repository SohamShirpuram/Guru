package com.janaseva.common;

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
 * Transactional outbox writer participating in the caller's database transaction.
 */
@Service
public class OutboxService {
    private final JdbcTemplate db;
    private final Clock clock;

    public OutboxService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public UUID enqueue(String aggregateType, UUID aggregateId, String eventType, String payload) {
        UUID id = UUID.randomUUID();
        UUID correlation;
        try {
            correlation = UUID.fromString(Objects.toString(MDC.get("correlation"), ""));
        } catch (IllegalArgumentException invalid) {
            correlation = UUID.randomUUID();
        }
        var now = Timestamp.from(clock.instant());
        db.update("""
            insert into foundation.transactional_outbox(
                id, aggregate_type, aggregate_id, event_type, payload, correlation_id, status, next_attempt_at, created_at)
            values (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?)
            """, id, aggregateType, aggregateId, eventType, payload, correlation, now, now);
        return id;
    }
}
