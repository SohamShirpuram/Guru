package com.janaseva.auth.otp;

import com.janaseva.auth.identity.Identifiers;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Cryptographic OTP generation (SecureRandom), keyed HMAC-SHA-256 digest binding,
 * destination normalization/masking, and trusted proxy IP extraction.
 */
@Component
public class OtpCrypto {
    private static final String HMAC_ALG = "HmacSHA256";
    private final SecureRandom random = new SecureRandom();
    private final byte[] hmacSecret;

    public OtpCrypto(Environment env, OtpPolicy policy) {
        String profile = String.join(",", env.getActiveProfiles());
        boolean prod = !profile.equals("test") && !profile.equals("dev");
        if (prod && policy.isMockEnabled()) {
            throw new IllegalStateException("Mock OTP delivery cannot be enabled in production");
        }
        String configured = env.getProperty("JANA_OTP_HMAC_SECRET", "");
        if (prod) {
            if (configured.isBlank() || configured.length() < 32) {
                throw new IllegalStateException("JANA_OTP_HMAC_SECRET missing or too short for production");
            }
            this.hmacSecret = configured.getBytes(StandardCharsets.UTF_8);
        } else if (!configured.isBlank()) {
            if (configured.length() < 32) {
                throw new IllegalStateException("JANA_OTP_HMAC_SECRET must be at least 32 characters");
            }
            this.hmacSecret = configured.getBytes(StandardCharsets.UTF_8);
        } else {
            byte[] ephemeral = new byte[32];
            random.nextBytes(ephemeral);
            this.hmacSecret = ephemeral;
        }
    }

    /** Generates a uniform 6-digit numeric OTP preserving leading zeroes. */
    public String generateSixDigitOtp() {
        int value = random.nextInt(1_000_000);
        return String.format("%06d", value);
    }

    /** Computes keyed HMAC-SHA-256 bound to challengeId, purpose, channel, and destination. */
    public String digest(UUID challengeId, OtpPurpose purpose, OtpChannel channel, String normalizedDestination, String otp) {
        if (otp == null || !otp.matches("[0-9]{6}")) {
            throw new IllegalArgumentException("OTP must be 6 numeric digits");
        }
        try {
            Mac mac = Mac.getInstance(HMAC_ALG);
            mac.init(new SecretKeySpec(hmacSecret, HMAC_ALG));
            String payload = challengeId + "|" + purpose.name() + "|" + channel.name() + "|" + normalizedDestination + "|" + otp;
            byte[] raw = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("HMAC computation failed", ex);
        }
    }

    public static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null) return false;
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256Hex(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            var sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException(ex);
        }
    }

    public static String normalizeDestination(OtpChannel channel, String destination) {
        return switch (channel) {
            case EMAIL -> Identifiers.email(destination);
            case SMS, WHATSAPP -> Identifiers.mobile(destination);
        };
    }

    public static String maskDestination(OtpChannel channel, String normalized) {
        if (channel == OtpChannel.EMAIL) {
            int at = normalized.indexOf('@');
            if (at <= 1) return "***" + normalized.substring(Math.max(0, at));
            return normalized.charAt(0) + "***" + normalized.substring(at);
        }
        if (normalized.length() <= 4) return "****";
        return normalized.substring(0, Math.min(3, normalized.length() - 4))
                + "*".repeat(Math.max(1, normalized.length() - 7))
                + normalized.substring(normalized.length() - 4);
    }

    /** Extracts client IP, honoring X-Forwarded-For ONLY when remoteIp is a configured trusted proxy. */
    public static String resolveClientIp(String remoteIp, String forwardedFor, List<String> trustedProxies) {
        String base = (remoteIp == null || remoteIp.isBlank()) ? "0.0.0.0" : remoteIp.strip();
        if (forwardedFor != null && !forwardedFor.isBlank() && trustedProxies.contains(base)) {
            String first = Arrays.stream(forwardedFor.split(","))
                    .map(String::strip)
                    .filter(s -> !s.isBlank() && s.matches("[0-9a-fA-F:.]{3,45}"))
                    .findFirst()
                    .orElse(base);
            return first;
        }
        return base;
    }
}
