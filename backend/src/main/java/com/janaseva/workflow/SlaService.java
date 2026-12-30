package com.janaseva.workflow;

import com.janaseva.common.OutboxService;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 12: Configurable SLA tracking, pause/resume, deduplicated escalation, and honest estimation.
 */
@Service
public class SlaService {
    public record Estimate(int estimatedHours, String uncertainty, long sampleSize) {}

    private final JdbcTemplate db;
    private final OutboxService outbox;
    private final Clock clock;

    public SlaService(JdbcTemplate db, OutboxService outbox, Clock clock) {
        this.db = db;
        this.outbox = outbox;
        this.clock = clock;
    }

    @Transactional
    public void startSla(UUID grievanceId, int slaHours, int escalationHours) {
        Instant now = clock.instant();
        db.update("""
            insert into foundation.sla_records(
                grievance_id, sla_hours, escalation_hours, started_at, due_at, escalation_at)
            values (?, ?, ?, ?, ?, ?)
            on conflict (grievance_id) do nothing
            """, grievanceId, slaHours, escalationHours, Timestamp.from(now),
                Timestamp.from(now.plusSeconds(slaHours * 3600L)),
                Timestamp.from(now.plusSeconds(escalationHours * 3600L)));
    }

    @Transactional
    public void pause(UUID grievanceId) {
        db.update("""
            update foundation.sla_records set paused_at = ?, version = version + 1
            where grievance_id = ? and paused_at is null and resolved_at is null
            """, Timestamp.from(clock.instant()), grievanceId);
    }

    @Transactional
    public void resume(UUID grievanceId) {
        var rows = db.query("""
            select paused_at, due_at, escalation_at from foundation.sla_records
            where grievance_id = ? and paused_at is not null
            """, (rs, n) -> new Instant[] {
                rs.getTimestamp(1).toInstant(), rs.getTimestamp(2).toInstant(), rs.getTimestamp(3).toInstant()
            }, grievanceId);
        if (rows.isEmpty()) return;
        long pausedSecs = Math.max(0, Duration.between(rows.getFirst()[0], clock.instant()).getSeconds());
        db.update("""
            update foundation.sla_records
            set paused_at = null,
                accumulated_pause_seconds = accumulated_pause_seconds + ?,
                due_at = ?,
                escalation_at = ?,
                version = version + 1
            where grievance_id = ?
            """, pausedSecs,
                Timestamp.from(rows.getFirst()[1].plusSeconds(pausedSecs)),
                Timestamp.from(rows.getFirst()[2].plusSeconds(pausedSecs)),
                grievanceId);
    }

    @Transactional
    public boolean checkAndEscalate(UUID grievanceId) {
        Instant now = clock.instant();
        int breached = db.update("""
            update foundation.sla_records set breached = true, version = version + 1
            where grievance_id = ? and breached = false and paused_at is null and resolved_at is null and due_at <= ?
            """, grievanceId, Timestamp.from(now));
        int escalated = db.update("""
            update foundation.sla_records set escalated = true, version = version + 1
            where grievance_id = ? and escalated = false and paused_at is null and resolved_at is null and escalation_at <= ?
            """, grievanceId, Timestamp.from(now));
        if (escalated == 1) {
            outbox.enqueue("GRIEVANCE", grievanceId, "SLA_ESCALATED", "{\"breached\":" + (breached == 1) + "}");
            return true;
        }
        return false;
    }

    public Estimate estimateResolution(UUID municipalityId, UUID categoryId, int defaultSlaHours) {
        Long count = db.queryForObject("""
            select count(*) from foundation.sla_records s
            join foundation.grievances g on g.id = s.grievance_id
            where g.municipality_id = ? and g.category_id = ? and s.resolved_at is not null
            """, Long.class, municipalityId, categoryId);
        if (count == null || count < 3) {
            return new Estimate(defaultSlaHours, "HIGH_INSUFFICIENT_HISTORY", count == null ? 0 : count);
        }
        Double avgHours = db.queryForObject("""
            select avg(extract(epoch from (s.resolved_at - s.started_at)) / 3600.0)
            from foundation.sla_records s
            join foundation.grievances g on g.id = s.grievance_id
            where g.municipality_id = ? and g.category_id = ? and s.resolved_at is not null
            """, Double.class, municipalityId, categoryId);
        int est = avgHours == null ? defaultSlaHours : Math.max(1, (int) Math.round(avgHours));
        return new Estimate(est, "MODERATE", count);
    }
}
