package com.janaseva.notification;

import com.janaseva.common.FeatureFlags;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Module 17 (Part A): Deduplicated multichannel notifications and in-app notification inbox.
 */
@Service
public class NotificationService {
    public record NotificationView(UUID id, String channel, String eventType, String title, String body, String status) {}

    private final JdbcTemplate db;
    private final FeatureFlags flags;

    public NotificationService(JdbcTemplate db, FeatureFlags flags) {
        this.db = db;
        this.flags = flags;
    }

    @Transactional
    public UUID sendDeduplicated(UUID recipientId, String channel, String eventType,
                                 String resourceType, UUID resourceId, String dedupKey,
                                 String title, String body) {
        var existing = db.queryForList("select id from foundation.notifications where dedup_key = ?", UUID.class, dedupKey);
        if (!existing.isEmpty()) return existing.getFirst();

        UUID id = UUID.randomUUID();
        String status = ("IN_APP".equals(channel) || flags.isNotificationsMockEnabled()) ? "SENT" : "PENDING";
        try {
            db.update("""
                insert into foundation.notifications(
                    id, recipient_id, channel, event_type, resource_type, resource_id, dedup_key, title, body, status, attempts)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 1)
                """, id, recipientId, channel, eventType, resourceType, resourceId, dedupKey, title, body, status);
        } catch (DataIntegrityViolationException ex) {
            return db.queryForObject("select id from foundation.notifications where dedup_key = ?", UUID.class, dedupKey);
        }
        return id;
    }

    public List<NotificationView> listForRecipient(UUID recipientId) {
        return db.query("""
            select id, channel, event_type, title, body, status
            from foundation.notifications where recipient_id = ? order by created_at desc limit 50
            """, (rs, n) -> new NotificationView(
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6)), recipientId);
    }
}
