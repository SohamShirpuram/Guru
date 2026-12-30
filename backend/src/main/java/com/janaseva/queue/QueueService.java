package com.janaseva.queue;

import com.janaseva.audit.BusinessAuditService;
import com.janaseva.common.BusinessException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 8: Authoritative PostgreSQL-backed area-wise complaint queue.
 * Enforces sequential processing per lane_key (one ACTIVE_PROCESSING ordinary complaint per lane).
 */
@Service
public class QueueService {
    public record QueueEntry(UUID id, UUID grievanceId, String laneKey, String state, long positionSeq, boolean critical) {}

    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final BusinessAuditService audit;

    public QueueService(JdbcTemplate db, StringRedisTemplate redis, BusinessAuditService audit) {
        this.db = db;
        this.redis = redis;
        this.audit = audit;
    }

    public static String laneKey(UUID municipalityId, UUID wardId, UUID departmentId) {
        return municipalityId + ":" + wardId + ":" + departmentId;
    }

    @Transactional
    public QueueEntry enqueue(UUID grievanceId) {
        var existing = db.query("""
            select id, grievance_id, lane_key, queue_state, position_seq, is_critical
            from foundation.complaint_queues where grievance_id = ?
            """, (rs, n) -> new QueueEntry(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getLong(5), rs.getBoolean(6)), grievanceId);
        if (!existing.isEmpty()) return existing.getFirst();

        var gRows = db.query("""
            select municipality_id, ward_id, department_id, severity
            from foundation.grievances where id = ? and soft_deleted = false
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getObject(3, UUID.class), rs.getString(4)
            }, grievanceId);
        if (gRows.isEmpty() || gRows.getFirst()[2] == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "NOT_ROUTED", "Grievance must be routed before queueing");
        }
        UUID muniId = (UUID) gRows.getFirst()[0];
        UUID wardId = (UUID) gRows.getFirst()[1];
        UUID deptId = (UUID) gRows.getFirst()[2];
        String severity = (String) gRows.getFirst()[3];
        String lane = laneKey(muniId, wardId, deptId);
        boolean critical = "CRITICAL".equals(severity);
        UUID entryId = UUID.randomUUID();

        try {
            db.update("""
                insert into foundation.complaint_queues(
                    id, grievance_id, municipality_id, ward_id, department_id, lane_key, severity, is_critical)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, entryId, grievanceId, muniId, wardId, deptId, lane, severity, critical);
        } catch (DataIntegrityViolationException ex) {
            return db.query("""
                select id, grievance_id, lane_key, queue_state, position_seq, is_critical
                from foundation.complaint_queues where grievance_id = ?
                """, (rs, n) -> new QueueEntry(
                    rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                    rs.getString(4), rs.getLong(5), rs.getBoolean(6)), grievanceId).getFirst();
        }
        db.update("update foundation.grievances set status = 'QUEUED', updated_at = now() where id = ?", grievanceId);
        return db.query("""
            select id, grievance_id, lane_key, queue_state, position_seq, is_critical
            from foundation.complaint_queues where id = ?
            """, (rs, n) -> new QueueEntry(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getLong(5), rs.getBoolean(6)), entryId).getFirst();
    }

    /**
     * Claims the next waiting ordinary complaint in the lane if no ordinary complaint is currently ACTIVE_PROCESSING.
     */
    @Transactional
    public Optional<QueueEntry> claimNextOrdinary(String laneKey, UUID officerId) {
        db.queryForObject("select pg_advisory_xact_lock(?)", Object.class, (long) laneKey.hashCode());
        Integer activeCount = db.queryForObject("""
            select count(*) from foundation.complaint_queues
            where lane_key = ? and queue_state = 'ACTIVE_PROCESSING' and is_critical = false
            """, Integer.class, laneKey);
        if (activeCount != null && activeCount > 0) {
            return Optional.empty();
        }
        var next = db.query("""
            select id, grievance_id, lane_key, queue_state, position_seq, is_critical
            from foundation.complaint_queues
            where lane_key = ? and queue_state = 'WAITING' and is_critical = false
            order by position_seq asc
            limit 1
            for update skip locked
            """, (rs, n) -> new QueueEntry(
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3),
                rs.getString(4), rs.getLong(5), rs.getBoolean(6)), laneKey);
        if (next.isEmpty()) return Optional.empty();
        QueueEntry entry = next.getFirst();
        db.update("""
            update foundation.complaint_queues
            set queue_state = 'ACTIVE_PROCESSING', activated_at = now(), version = version + 1
            where id = ? and queue_state = 'WAITING'
            """, entry.id());
        audit.record(officerId, "HUMAN", "QUEUE_CLAIMED", "QUEUE", entry.id(), laneKey);
        return Optional.of(new QueueEntry(entry.id(), entry.grievanceId(), entry.laneKey(),
                "ACTIVE_PROCESSING", entry.positionSeq(), entry.critical()));
    }

    @Transactional
    public void release(UUID grievanceId, UUID actorId, String reason) {
        if (!releaseIfActive(grievanceId, actorId, reason)) {
            throw new BusinessException(HttpStatus.CONFLICT, "QUEUE_NOT_ACTIVE", "Queue entry is not actively processing");
        }
    }

    @Transactional
    public boolean releaseIfActive(UUID grievanceId, UUID actorId, String reason) {
        int updated = db.update("""
            update foundation.complaint_queues
            set queue_state = 'RELEASED', released_at = now(), version = version + 1
            where grievance_id = ? and queue_state = 'ACTIVE_PROCESSING'
            """, grievanceId);
        if (updated == 0) return false;
        audit.record(actorId, "HUMAN", "QUEUE_RELEASED", "GRIEVANCE", grievanceId, reason);
        return true;
    }

    @Transactional
    public void remove(UUID grievanceId, UUID actorId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "REMOVAL_REASON_REQUIRED", "Removal reason is mandatory");
        }
        if (!removeIfPresent(grievanceId, actorId, reason)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "QUEUE_ENTRY_NOT_FOUND", "Active/waiting queue entry not found");
        }
    }

    @Transactional
    public boolean removeIfPresent(UUID grievanceId, UUID actorId, String reason) {
        int updated = db.update("""
            update foundation.complaint_queues
            set queue_state = 'REMOVED', released_at = now(), removal_reason = ?, version = version + 1
            where grievance_id = ? and queue_state in ('WAITING','ACTIVE_PROCESSING')
            """, reason.strip(), grievanceId);
        if (updated == 0) return false;
        audit.record(actorId, "HUMAN", "QUEUE_REMOVED", "GRIEVANCE", grievanceId, reason.strip());
        return true;
    }

    public long positionForOwner(UUID grievanceId, UUID ownerId) {
        var rows = db.query("""
            select q.lane_key, q.position_seq, q.queue_state
            from foundation.complaint_queues q
            join foundation.grievances g on g.id = q.grievance_id
            where q.grievance_id = ? and g.owner_id = ?
            """, (rs, n) -> new Object[] { rs.getString(1), rs.getLong(2), rs.getString(3) }, grievanceId, ownerId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "QUEUE_ENTRY_NOT_FOUND", "Queue entry not found");
        }
        String lane = (String) rows.getFirst()[0];
        long seq = (long) rows.getFirst()[1];
        String state = (String) rows.getFirst()[2];
        if (!"WAITING".equals(state) && !"ACTIVE_PROCESSING".equals(state)) return 0L;
        Long ahead = db.queryForObject("""
            select count(*) from foundation.complaint_queues
            where lane_key = ? and queue_state in ('WAITING','ACTIVE_PROCESSING') and position_seq <= ?
            """, Long.class, lane, seq);
        long pos = ahead == null ? 0L : ahead;
        try {
            redis.opsForValue().set("queue:pos:" + grievanceId, Long.toString(pos), Duration.ofMinutes(2));
        } catch (RuntimeException ignored) {}
        return pos;
    }
}
