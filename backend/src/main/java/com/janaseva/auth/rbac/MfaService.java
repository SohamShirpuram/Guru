package com.janaseva.auth.rbac;

import com.janaseva.common.BusinessException;
import com.janaseva.common.IdempotencyService;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.MessageDigest;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Phase 6: TOTP (RFC 6238) with AES-GCM encrypted secrets, single-use recovery codes,
 * and configurable WebAuthn/Passkey registration and assertion verification.
 */
@Service
public class MfaService {
    private static final String BASE32 = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private final JdbcTemplate db;
    private final StringRedisTemplate redis;
    private final Clock clock;
    private final byte[] aesKey;
    private final String rpId;
    private final List<String> allowedOrigins;
    private final SecureRandom random = new SecureRandom();

    public MfaService(
            JdbcTemplate db,
            StringRedisTemplate redis,
            Clock clock,
            Environment env,
            @Value("${JANA_MFA_ENCRYPTION_KEY:}") String encKey,
            @Value("${jana.webauthn.rp-id:localhost}") String rpId,
            @Value("${jana.webauthn.allowed-origins:https://localhost}") List<String> allowedOrigins) {
        this.db = db;
        this.redis = redis;
        this.clock = clock;
        this.rpId = rpId;
        this.allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);

        var profiles = java.util.Arrays.asList(env.getActiveProfiles());
        boolean prod = !profiles.contains("test") && !profiles.contains("dev");
        if (prod && (encKey == null || encKey.length() < 32)) {
            throw new IllegalStateException("JANA_MFA_ENCRYPTION_KEY (min 32 chars) required in production");
        }
        byte[] keySource = (encKey == null || encKey.length() < 32)
                ? "dev-only-mfa-encryption-key-32bytes!".getBytes(StandardCharsets.UTF_8)
                : encKey.getBytes(StandardCharsets.UTF_8);
        try {
            this.aesKey = MessageDigest.getInstance("SHA-256").digest(keySource);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    @Transactional
    public String enrollTotp(UUID userId, String label) {
        byte[] secret = new byte[20];
        random.nextBytes(secret);
        String base32Secret = encodeBase32(secret);
        String encrypted = encrypt(base32Secret);
        Integer exists = db.queryForObject(
                "select count(*) from foundation.mfa_totp_enrollments where user_id = ?", Integer.class, userId);
        if (exists != null && exists > 0) {
            db.update("""
                update foundation.mfa_totp_enrollments
                set encrypted_secret = ?, enabled = false, confirmed_at = null
                where user_id = ?
                """, encrypted, userId);
        } else {
            db.update("""
                insert into foundation.mfa_totp_enrollments(user_id, encrypted_secret, enabled)
                values (?, ?, false)
                """, userId, encrypted);
        }
        return "otpauth://totp/JanaSeva:" + label + "?secret=" + base32Secret + "&issuer=JanaSeva";
    }

    @Transactional
    public void confirmTotp(UUID userId, String code) {
        var rows = db.queryForList(
                "select encrypted_secret from foundation.mfa_totp_enrollments where user_id = ?", String.class, userId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "TOTP_NOT_ENROLLED", "TOTP enrollment not found");
        }
        String secret = decrypt(rows.getFirst());
        if (!verifyTotpCode(userId, secret, code)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_TOTP", "Invalid TOTP code");
        }
        db.update("update foundation.mfa_totp_enrollments set enabled = true, confirmed_at = ? where user_id = ?",
                Timestamp.from(clock.instant()), userId);
    }

    public boolean verifyTotp(UUID userId, String code) {
        var rows = db.queryForList(
                "select encrypted_secret from foundation.mfa_totp_enrollments where user_id = ? and enabled = true",
                String.class, userId);
        if (rows.isEmpty()) return false;
        return verifyTotpCode(userId, decrypt(rows.getFirst()), code);
    }

    public boolean hasActiveMfa(UUID userId) {
        Integer totp = db.queryForObject(
                "select count(*) from foundation.mfa_totp_enrollments where user_id = ? and enabled = true",
                Integer.class, userId);
        Integer passkey = db.queryForObject(
                "select count(*) from foundation.webauthn_credentials where user_id = ?",
                Integer.class, userId);
        return (totp != null && totp > 0) || (passkey != null && passkey > 0);
    }

    @Transactional
    public List<String> generateRecoveryCodes(UUID userId) {
        db.update("update foundation.mfa_recovery_codes set consumed_at = ? where user_id = ? and consumed_at is null",
                Timestamp.from(clock.instant()), userId);
        List<String> rawCodes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            String code = randomCode(10);
            rawCodes.add(code);
            db.update("insert into foundation.mfa_recovery_codes(user_id, code_digest) values (?, ?)",
                    userId, IdempotencyService.sha256(code));
        }
        return rawCodes;
    }

    @Transactional
    public boolean consumeRecoveryCode(UUID userId, String code) {
        if (code == null || code.isBlank()) return false;
        String digest = IdempotencyService.sha256(code.strip());
        int updated = db.update("""
            update foundation.mfa_recovery_codes set consumed_at = ?
            where user_id = ? and code_digest = ? and consumed_at is null
            """, Timestamp.from(clock.instant()), userId, digest);
        return updated == 1;
    }

    @Transactional
    public String beginWebAuthnChallenge(UUID userId, String purpose) {
        byte[] buf = new byte[32];
        random.nextBytes(buf);
        String challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        db.update("""
            insert into foundation.webauthn_challenges(user_id, challenge_b64, purpose, expires_at)
            values (?, ?, ?, ?)
            """, userId, challenge, purpose, Timestamp.from(clock.instant().plusSeconds(300)));
        return challenge;
    }

    @Transactional
    public void registerPasskey(UUID userId, String challengeB64, String origin, String credentialId,
                                String publicKeySpkiBase64, String algorithm, String label) {
        consumeChallenge(userId, challengeB64, "REGISTER");
        validateOrigin(origin);
        db.update("""
            insert into foundation.webauthn_credentials(
                user_id, credential_id, public_key_spki, algorithm, sign_count, rp_id, label)
            values (?, ?, ?, ?, 0, ?, ?)
            """, userId, credentialId, publicKeySpkiBase64, algorithm, rpId, label);
    }

    @Transactional
    public UUID verifyPasskeyAssertion(UUID userId, String challengeB64, String origin, String credentialId,
                                       byte[] signedData, byte[] signatureBytes, long newSignCount) {
        consumeChallenge(userId, challengeB64, "ASSERT");
        validateOrigin(origin);
        var rows = db.query("""
            select user_id, public_key_spki, algorithm, sign_count, rp_id
            from foundation.webauthn_credentials where credential_id = ? and user_id = ?
            """, (rs, n) -> new Object[] {
                rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getLong(4), rs.getString(5)
            }, credentialId, userId);
        if (rows.isEmpty()) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "PASSKEY_NOT_FOUND", "Unknown credential");
        }
        String spkiB64 = (String) rows.getFirst()[1];
        String alg = (String) rows.getFirst()[2];
        long prevCount = (long) rows.getFirst()[3];
        String credRpId = (String) rows.getFirst()[4];
        if (!rpId.equals(credRpId) || (newSignCount > 0 && newSignCount <= prevCount)) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "PASSKEY_REPLAY_OR_RP_MISMATCH", "Passkey check failed");
        }
        try {
            byte[] keyBytes = Base64.getDecoder().decode(spkiB64);
            KeyFactory kf = KeyFactory.getInstance("ES256".equals(alg) ? "EC" : "RSA");
            PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(keyBytes));
            Signature sig = Signature.getInstance("ES256".equals(alg) ? "SHA256withECDSA" : "SHA256withRSA");
            sig.initVerify(pub);
            sig.update(signedData);
            if (!sig.verify(signatureBytes)) {
                throw new BusinessException(HttpStatus.UNAUTHORIZED, "PASSKEY_INVALID_SIGNATURE", "Invalid passkey signature");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "PASSKEY_INVALID", "Passkey verification failed");
        }
        db.update("update foundation.webauthn_credentials set sign_count = ? where credential_id = ?",
                newSignCount, credentialId);
        return userId;
    }

    private void consumeChallenge(UUID userId, String challengeB64, String purpose) {
        int updated = db.update("""
            update foundation.webauthn_challenges set consumed_at = ?
            where challenge_b64 = ? and purpose = ? and (user_id is null or user_id = ?)
              and consumed_at is null and expires_at > ?
            """, Timestamp.from(clock.instant()), challengeB64, purpose, userId, Timestamp.from(clock.instant()));
        if (updated == 0) {
            throw new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_WEBAUTHN_CHALLENGE",
                    "WebAuthn challenge expired, missing, or already used");
        }
    }

    private void validateOrigin(String origin) {
        if (origin == null || !allowedOrigins.contains(origin)) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "UNTRUSTED_ORIGIN", "Untrusted WebAuthn origin");
        }
    }

    public String computeTotpForStep(String base32Secret, long step) {
        try {
            byte[] key = decodeBase32(base32Secret);
            byte[] msg = ByteBuffer.allocate(8).putLong(step).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(msg);
            int offset = hash[hash.length - 1] & 0x0F;
            int bin = ((hash[offset] & 0x7F) << 24) | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8) | (hash[offset + 3] & 0xFF);
            return String.format("%06d", bin % 1_000_000);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private boolean verifyTotpCode(UUID userId, String base32Secret, String code) {
        if (code == null || !code.matches("[0-9]{6}")) return false;
        long currentStep = clock.instant().getEpochSecond() / 30L;
        for (long delta = -1; delta <= 1; delta++) {
            long step = currentStep + delta;
            String expected = computeTotpForStep(base32Secret, step);
            if (MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), code.getBytes(StandardCharsets.UTF_8))) {
                String replayKey = "mfa:totp:used:" + userId + ":" + step;
                try {
                    Boolean firstUse = redis.opsForValue().setIfAbsent(replayKey, "1", Duration.ofSeconds(90));
                    return Boolean.TRUE.equals(firstUse);
                } catch (RuntimeException ex) {
                    throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "MFA_STORE_UNAVAILABLE", "Redis unavailable");
                }
            }
        }
        return false;
    }

    private String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[12];
            random.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ct.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ct, 0, combined, iv.length, ct.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String decrypt(String encoded) {
        try {
            byte[] combined = Base64.getDecoder().decode(encoded);
            byte[] iv = new byte[12];
            byte[] ct = new byte[combined.length - 12];
            System.arraycopy(combined, 0, iv, 0, 12);
            System.arraycopy(combined, 12, ct, 0, ct.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), new GCMParameterSpec(128, iv));
            return new String(cipher.doFinal(ct), StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String randomCode(int len) {
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        var sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
        return sb.toString();
    }

    private static String encodeBase32(byte[] data) {
        var sb = new StringBuilder();
        int buffer = 0, bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                sb.append(BASE32.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) sb.append(BASE32.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        return sb.toString();
    }

    private static byte[] decodeBase32(String s) {
        int buffer = 0, bitsLeft = 0;
        List<Byte> bytes = new ArrayList<>();
        for (char c : s.toUpperCase().toCharArray()) {
            int val = BASE32.indexOf(c);
            if (val < 0) continue;
            buffer = (buffer << 5) | val;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                bytes.add((byte) ((buffer >> (bitsLeft - 8)) & 0xFF));
                bitsLeft -= 8;
            }
        }
        byte[] out = new byte[bytes.size()];
        for (int i = 0; i < bytes.size(); i++) out[i] = bytes.get(i);
        return out;
    }
}
