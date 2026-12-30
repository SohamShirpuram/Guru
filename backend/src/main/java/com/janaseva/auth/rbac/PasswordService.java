package com.janaseva.auth.rbac;

import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 5: Argon2id password hashing (19 MiB, 2 iterations, 1 parallelism for Render Free 512 MB),
 * strength validation, single-use reset tokens, brute-force lockout, and session revocation.
 */
@Service
public class PasswordService {
    private static final Set<String> COMMON_WEAK = Set.of(
            "password1234", "123456789012", "qwertyuiop12", "admin1234567", "janaseva1234", "letmein12345");

    private final Argon2PasswordEncoder encoder = new Argon2PasswordEncoder(16, 32, 1, 19456, 2);
    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    public PasswordService(JdbcTemplate db, StringRedisTemplate redis, Clock clock) {
        this.db = db;
        this.redis = redis;
        this.clock = clock;
    }

    public void validateStrength(String rawPassword, boolean isAdmin) {
        int minLen = isAdmin ? 15 : 12;
        if (rawPassword == null || rawPassword.length() < minLen || rawPassword.length() > 128) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "Password must be between " + minLen + " and 128 characters");
        }
        String lower = rawPassword.toLowerCase();
        if (COMMON_WEAK.contains(lower) || rawPassword.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "COMPROMISED_PASSWORD",
                    "Password is too common; choose a stronger password");
        }
        boolean hasLetter = rawPassword.chars().anyMatch(Character::isLetter);
        boolean hasDigit = rawPassword.chars().anyMatch(Character::isDigit);
        if (!hasLetter || !hasDigit) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "WEAK_PASSWORD",
                    "Password must contain both letters and digits");
        }
    }

    public String hash(String rawPassword) {
        return encoder.encode(rawPassword);
    }

    public boolean matches(String rawPassword, String encodedHash) {
        if (rawPassword == null || encodedHash == null) return false;
        return encoder.matches(rawPassword, encodedHash);
    }

    public void checkLoginBruteForce(String identifierKey) {
        String key = "auth:fail:" + IdempotencyService.sha256(identifierKey);
        try {
            String val = redis.opsForValue().get(key);
            if (val != null && Integer.parseInt(val) >= 5) {
                throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "ACCOUNT_TEMPORARILY_LOCKED",
                        "Too many failed login attempts; try again in 15 minutes");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "SECURITY_STORE_UNAVAILABLE",
                    "Authentication rate limiter unavailable");
        }
    }

    public void recordLoginFailure(String identifierKey) {
        String key = "auth:fail:" + IdempotencyService.sha256(identifierKey);
        try {
            Long count = redis.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redis.expire(key, Duration.ofMinutes(15));
            }
        } catch (RuntimeException ignored) {}
    }

    public void clearLoginFailures(String identifierKey) {
        try {
            redis.delete("auth:fail:" + IdempotencyService.sha256(identifierKey));
        } catch (RuntimeException ignored) {}
    }

    public void verifyCurrentPassword(UUID userId, String currentPassword) {
        String rateKey = "pwdchg:" + userId;
        checkLoginBruteForce(rateKey);
        var hashes = db.queryForList(
                "select foundation.get_user_password_hash_by_id(?)", String.class, userId);
        if (hashes.isEmpty() || hashes.getFirst() == null || !matches(currentPassword, hashes.getFirst())) {
            recordLoginFailure(rateKey);
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_CURRENT_PASSWORD", "Current password is incorrect");
        }
        clearLoginFailures(rateKey);
    }

    @Transactional
    public void changePassword(UUID userId, String currentPassword, String newPassword, Actor.Assurance assurance) {
        verifyCurrentPassword(userId, currentPassword);
        Boolean privileged = db.queryForObject("select foundation.is_privileged_user(?)", Boolean.class, userId);
        if (Boolean.TRUE.equals(privileged) && assurance != Actor.Assurance.MFA) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "MFA_REAUTH_REQUIRED",
                    "Privileged password change requires MFA assurance");
        }
        Boolean isAdmin = db.queryForObject("select foundation.is_admin_user(?)", Boolean.class, userId);
        setOrChangePassword(userId, newPassword, Boolean.TRUE.equals(isAdmin));
    }

    @Transactional
    public void setOrChangePassword(UUID userId, String newPassword, boolean isAdmin) {
        validateStrength(newPassword, isAdmin);
        String hashed = hash(newPassword);
        db.execute((java.sql.Connection c) -> {
            try (var ps = c.prepareStatement("select foundation.upsert_user_credential(?, ?)")) {
                ps.setObject(1, userId);
                ps.setString(2, hashed);
                ps.execute();
            }
            return null;
        });
        revokeAllUserSessions(userId, "INELIGIBLE");
    }

    @Transactional
    public String createResetToken(UUID userId) {
        byte[] buf = new byte[32];
        random.nextBytes(buf);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        String digest = IdempotencyService.sha256(rawToken);
        Instant expires = clock.instant().plusSeconds(900);
        db.update("""
            insert into foundation.password_reset_tokens(user_id, token_digest, expires_at)
            values (?, ?, ?)
            """, userId, digest, Timestamp.from(expires));
        return rawToken;
    }

    @Transactional
    public UUID consumeResetTokenAndSetPassword(String rawToken, String newPassword, boolean isAdmin) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN", "Invalid or expired reset token");
        }
        String digest = IdempotencyService.sha256(rawToken);
        var rows = db.query("""
            select id, user_id, expires_at, consumed_at
            from foundation.password_reset_tokens where token_digest = ?
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getObject(2, UUID.class),
                rs.getTimestamp(3).toInstant(), rs.getTimestamp(4)
            }, digest);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN", "Invalid or expired reset token");
        }
        UUID tokenId = (UUID) rows.getFirst()[0];
        UUID userId = (UUID) rows.getFirst()[1];
        Instant expiresAt = (Instant) rows.getFirst()[2];
        if (rows.getFirst()[3] != null || !clock.instant().isBefore(expiresAt)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN", "Invalid or expired reset token");
        }
        int updated = db.update("""
            update foundation.password_reset_tokens set consumed_at = ?
            where id = ? and consumed_at is null
            """, Timestamp.from(clock.instant()), tokenId);
        if (updated == 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_RESET_TOKEN", "Invalid or expired reset token");
        }
        setOrChangePassword(userId, newPassword, isAdmin);
        return userId;
    }

    private void revokeAllUserSessions(UUID userId, String reason) {
        Timestamp now = Timestamp.from(clock.instant());
        db.update("""
            update foundation.user_sessions
            set status = 'REVOKED', reason = ?, revoked_at = ?
            where user_id = ? and status = 'ACTIVE'
            """, reason, now, userId);
        db.update("""
            update foundation.token_families
            set revoked_at = ?
            where session_id in (select id from foundation.user_sessions where user_id = ?) and revoked_at is null
            """, now, userId);
    }
}
