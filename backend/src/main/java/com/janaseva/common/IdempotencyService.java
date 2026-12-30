package com.janaseva.common;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Actor- and operation-scoped idempotency store preventing duplicate submissions on network retries.
 */
@Service
public class IdempotencyService {
    public record CachedResult(int status, String body) {}

    private final JdbcTemplate db;
    private final Clock clock;

    public IdempotencyService(JdbcTemplate db, Clock clock) {
        this.db = db;
        this.clock = clock;
    }

    @Transactional
    public Optional<CachedResult> findExisting(UUID actorId, String operation, String key, String requestPayload) {
        if (key == null || key.isBlank()) return Optional.empty();
        String hash = sha256(requestPayload == null ? "" : requestPayload);
        var rows = db.query("""
            select request_hash, response_status, response_body, expires_at
            from foundation.idempotency_records
            where actor_id = ? and operation = ? and idempotency_key = ?
            """, (rs, n) -> new Object[] {
                rs.getString(1), rs.getInt(2), rs.getString(3), rs.getTimestamp(4).toInstant()
            }, actorId, operation, key.strip());
        if (rows.isEmpty()) return Optional.empty();
        Object[] row = rows.getFirst();
        if (((java.time.Instant) row[3]).isBefore(clock.instant())) {
            return Optional.empty();
        }
        if (!hash.equals(row[0])) {
            throw new BusinessException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "Idempotency-Key reused with different request payload");
        }
        return Optional.of(new CachedResult((int) row[1], (String) row[2]));
    }

    @Transactional
    public void save(UUID actorId, String operation, String key, String requestPayload, int status, String body) {
        if (key == null || key.isBlank()) return;
        String hash = sha256(requestPayload == null ? "" : requestPayload);
        var now = clock.instant();
        try {
            db.update("""
                insert into foundation.idempotency_records(
                    actor_id, operation, idempotency_key, request_hash, response_status, response_body, created_at, expires_at)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                """, actorId, operation, key.strip(), hash, status, body,
                    Timestamp.from(now), Timestamp.from(now.plusSeconds(86_400)));
        } catch (DataIntegrityViolationException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT",
                    "Concurrent duplicate idempotency key");
        }
    }

    public static String sha256(String value) {
        try {
            byte[] bytes = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
