package com.janaseva.auth.otp;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public final class OtpDomain {
    private OtpDomain() {}

    public enum DeliveryStatus {
        PENDING, SENT, FAILED, RETRYABLE_FAILURE, REJECTED
    }

    public record OtpRequest(
            UUID userId,
            UUID transactionId,
            String destination,
            OtpChannel channel,
            OtpPurpose purpose,
            OtpLanguage language,
            String remoteIp,
            String forwardedFor) {
        public OtpRequest {
            Objects.requireNonNull(transactionId, "transactionId required");
            Objects.requireNonNull(destination, "destination required");
            Objects.requireNonNull(channel, "channel required");
            Objects.requireNonNull(purpose, "purpose required");
            language = language == null ? OtpLanguage.EN : language;
        }
    }

    /** Publicly safe challenge summary; never contains plaintext OTP or raw secret. */
    public record OtpChallengeSummary(
            UUID challengeId,
            OtpChannel channel,
            OtpPurpose purpose,
            String maskedDestination,
            Instant expiresAt,
            DeliveryStatus deliveryStatus) {}

    public record OtpVerifyRequest(
            UUID challengeId,
            UUID userId,
            UUID transactionId,
            String destination,
            OtpChannel channel,
            OtpPurpose purpose,
            String otp) {
        public OtpVerifyRequest {
            Objects.requireNonNull(challengeId, "challengeId required");
            Objects.requireNonNull(transactionId, "transactionId required");
            Objects.requireNonNull(destination, "destination required");
            Objects.requireNonNull(channel, "channel required");
            Objects.requireNonNull(purpose, "purpose required");
            Objects.requireNonNull(otp, "otp required");
        }
    }

    /**
     * Short-lived, single-use, purpose-bound verification result.
     * Never grants a JWT directly; future login/recovery/MFA services must consume it atomically.
     */
    public record OtpVerificationResult(
            UUID receiptId,
            UUID challengeId,
            UUID userId,
            UUID transactionId,
            OtpChannel channel,
            OtpPurpose purpose,
            String normalizedDestination,
            Instant verifiedAt,
            Instant expiresAt,
            String audience) {
        public static final String AUDIENCE = "janaseva-otp-internal";
    }

    public record OtpDeliveryRequest(
            UUID requestId,
            UUID challengeId,
            String normalizedDestination,
            OtpChannel channel,
            OtpPurpose purpose,
            OtpLanguage language,
            String otp,
            int ttlMinutes) {}

    public record OtpDeliveryResult(
            UUID requestId,
            String providerMessageId,
            DeliveryStatus status,
            String sanitizedError) {}

    public interface OtpRiskEvaluator {
        void evaluate(OtpRequest request, String clientIp);
    }

    public static class OtpException extends RuntimeException {
        private final String code;
        public OtpException(String code, String message) {
            super(message);
            this.code = code;
        }
        public String code() { return code; }
    }
}
