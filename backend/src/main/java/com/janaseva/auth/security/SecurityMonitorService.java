package com.janaseva.auth.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phases 17-18: Security event detection and keyed HMAC-SHA-256 tamper-evident audit chain.
 * Note: Application-level HMAC chaining detects tampering after the fact; it does not replace
 * external WORM log retention against a compromised DB superuser.
 */
@Service
public class SecurityMonitorService {
    public enum Severity { INFO, LOW, MEDIUM, HIGH, CRITICAL }

    private static final String ZERO_HMAC = "0".repeat(64);
    private final JdbcTemplate db;
    private final Clock clock;
    private final byte[] hmacKey;

    public SecurityMonitorService(JdbcTemplate db, Clock clock, Environment env,
                                  @Value("${JANA_AUDIT_HMAC_SECRET:}") String secret) {
        this.db = db;
        this.clock = clock;
        var profiles = Arrays.asList(env.getActiveProfiles());
        boolean prod = !profiles.contains("test") && !profiles.contains("dev");
        if (prod && (secret == null || secret.length() < 32)) {
            throw new IllegalStateException("JANA_AUDIT_HMAC_SECRET (min 32 chars) required in production");
        }
        String effective = (secret == null || secret.length() < 32)
                ? "dev-only-audit-hmac-secret-32-chars!!"
                : secret;
        this.hmacKey = effective.getBytes(StandardCharsets.UTF_8);
    }

    @Transactional
    public UUID recordDetection(String eventType, Severity severity, UUID actorId, String sourceKey, String detail) {
        UUID id = UUID.randomUUID();
        UUID corr = correlation();
        var now = Timestamp.from(clock.instant());
        db.update("""
            insert into foundation.security_detections(
                id, event_type, severity, actor_id, source_key, detail, correlation_id, occurred_at)
            values (?, ?, ?, ?, ?, ?, ?, ?)
            """, id, eventType, severity.name(), actorId, sourceKey,
                detail == null ? null : detail.substring(0, Math.min(256, detail.length())), corr, now);

        appendToAuditChain(id, now);
        return id;
    }

    private synchronized void appendToAuditChain(UUID eventRef, Timestamp now) {
        List<String> last = db.queryForList(
                "select entry_hmac from foundation.audit_chain order by seq desc limit 1", String.class);
        String prev = last.isEmpty() ? ZERO_HMAC : last.getFirst();
        String entry = hmac(prev + "|" + eventRef + "|" + now.toInstant().toEpochMilli());
        db.update("""
            insert into foundation.audit_chain(event_ref, prev_hmac, entry_hmac, occurred_at)
            values (?, ?, ?, ?)
            """, eventRef, prev, entry, now);
    }

    public boolean verifyChainIntegrity() {
        var rows = db.query("""
            select event_ref, prev_hmac, entry_hmac, occurred_at from foundation.audit_chain order by seq asc
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant().toEpochMilli()
            });
        String expectedPrev = ZERO_HMAC;
        for (Object[] r : rows) {
            String prev = (String) r[1];
            String actualEntry = (String) r[2];
            if (!expectedPrev.equals(prev)) return false;
            String expectedEntry = hmac(prev + "|" + r[0] + "|" + r[3]);
            if (!MessageDigest.isEqual(expectedEntry.getBytes(StandardCharsets.UTF_8),
                    actualEntry.getBytes(StandardCharsets.UTF_8))) {
                return false;
            }
            expectedPrev = actualEntry;
        }
        return true;
    }

    private String hmac(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder(raw.length * 2);
            for (byte b : raw) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static UUID correlation() {
        try { return UUID.fromString(Objects.toString(MDC.get("correlation"), "")); }
        catch (IllegalArgumentException ex) { return UUID.randomUUID(); }
    }
}
