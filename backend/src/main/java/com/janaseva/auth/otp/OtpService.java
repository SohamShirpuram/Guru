package com.janaseva.auth.otp;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * Reusable multichannel OTP orchestration service.
 * Enforces purpose/channel/identity isolation, rate limiting, atomic Redis verification,
 * and PostgreSQL audit logging without issuing JWTs or exposing plaintext OTPs.
 */
@Service
public class OtpService {
    private final OtpPolicy policy;
    private final OtpCrypto crypto;
    private final RedisOtpStore store;
    private final OtpRateLimiter rateLimiter;
    private final OtpAuditStore audit;
    private final List<OtpDeliveryAdapter> adapters;
    private final List<OtpDomain.OtpRiskEvaluator> riskEvaluators;
    private final Clock clock;

    public OtpService(
            OtpPolicy policy,
            OtpCrypto crypto,
            RedisOtpStore store,
            OtpRateLimiter rateLimiter,
            OtpAuditStore audit,
            List<OtpDeliveryAdapter> adapters,
            List<OtpDomain.OtpRiskEvaluator> riskEvaluators,
            Clock clock) {
        this.policy = policy;
        this.crypto = crypto;
        this.store = store;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.adapters = adapters;
        this.riskEvaluators = riskEvaluators;
        this.clock = clock;
    }

    public OtpDomain.OtpChallengeSummary requestOtp(OtpDomain.OtpRequest request) {
        validateChannelPurpose(request.channel(), request.purpose());
        String normalized = OtpCrypto.normalizeDestination(request.channel(), request.destination());
        String masked = OtpCrypto.maskDestination(request.channel(), normalized);
        String destHash = OtpCrypto.sha256Hex(normalized);
        String clientIp = OtpCrypto.resolveClientIp(request.remoteIp(), request.forwardedFor(), policy.getTrustedProxies());
        String ipHash = OtpCrypto.sha256Hex(clientIp);

        for (var hook : riskEvaluators) {
            hook.evaluate(request, clientIp);
        }

        UUID challengeId = UUID.randomUUID();
        try {
            rateLimiter.checkAndRecordSend(request.purpose(), request.channel(), destHash, request.userId(), ipHash);
        } catch (OtpDomain.OtpException ex) {
            audit.record(challengeId, request.userId(), request.transactionId(), request.channel(),
                    request.purpose(), masked, "RATE_LIMITED", null, ex.code(), null);
            throw ex;
        }

        String otp = crypto.generateSixDigitOtp();
        Instant now = clock.instant();
        Instant expiresAt = now.plusSeconds(policy.getTtlSeconds());
        String digest = crypto.digest(challengeId, request.purpose(), request.channel(), normalized, otp);

        store.storeChallenge(
                challengeId, digest, request.purpose(), request.channel(), destHash,
                request.userId(), request.transactionId(), expiresAt,
                policy.getMaxAttempts(), policy.getTtlSeconds());

        audit.record(challengeId, request.userId(), request.transactionId(), request.channel(),
                request.purpose(), masked, "REQUESTED", OtpDomain.DeliveryStatus.PENDING, null, null);

        OtpDeliveryAdapter adapter = adapters.stream()
                .filter(a -> a.supports(request.channel()))
                .findFirst()
                .orElseThrow(() -> new OtpDomain.OtpException("NO_DELIVERY_ADAPTER", "No adapter for " + request.channel()));

        var deliveryReq = new OtpDomain.OtpDeliveryRequest(
                UUID.randomUUID(), challengeId, normalized, request.channel(), request.purpose(),
                request.language(), otp, Math.max(1, policy.getTtlSeconds() / 60));

        OtpDomain.OtpDeliveryResult result = adapter.deliver(deliveryReq);
        boolean sent = result.status() == OtpDomain.DeliveryStatus.SENT;
        audit.record(challengeId, request.userId(), request.transactionId(), request.channel(),
                request.purpose(), masked, sent ? "DELIVERED" : "DELIVERY_FAILED",
                result.status(), result.sanitizedError(), result.providerMessageId());

        return new OtpDomain.OtpChallengeSummary(
                challengeId, request.channel(), request.purpose(), masked, expiresAt, result.status());
    }

    public OtpDomain.OtpVerificationResult verifyOtp(OtpDomain.OtpVerifyRequest request) {
        validateChannelPurpose(request.channel(), request.purpose());
        String normalized = OtpCrypto.normalizeDestination(request.channel(), request.destination());
        String masked = OtpCrypto.maskDestination(request.channel(), normalized);
        String destHash = OtpCrypto.sha256Hex(normalized);

        rateLimiter.checkAndRecordVerify(destHash, request.userId());

        if (!request.otp().matches("[0-9]{6}")) {
            audit.record(request.challengeId(), request.userId(), request.transactionId(), request.channel(),
                    request.purpose(), masked, "FAILED_ATTEMPT", null, "INVALID_FORMAT", null);
            throw new OtpDomain.OtpException("OTP_INVALID", "Invalid OTP");
        }

        String candidateDigest = crypto.digest(
                request.challengeId(), request.purpose(), request.channel(), normalized, request.otp());

        String outcome = store.verifyAndConsume(
                request.challengeId(), candidateDigest, request.purpose(), request.channel(),
                destHash, request.userId(), request.transactionId());

        if (!"VERIFIED".equals(outcome)) {
            String eventType = "EXPIRED".equals(outcome) ? "EXPIRED"
                    : outcome.startsWith("NOT_PENDING:") ? "REPLAY_BLOCKED" : "FAILED_ATTEMPT";
            audit.record(request.challengeId(), request.userId(), request.transactionId(), request.channel(),
                    request.purpose(), masked, eventType, null, outcome, null);
            throw new OtpDomain.OtpException("OTP_VERIFICATION_FAILED", "OTP verification failed");
        }

        Instant now = clock.instant();
        var receipt = new OtpDomain.OtpVerificationResult(
                UUID.randomUUID(),
                request.challengeId(),
                request.userId(),
                request.transactionId(),
                request.channel(),
                request.purpose(),
                normalized,
                now,
                now.plusSeconds(policy.getReceiptTtlSeconds()),
                OtpDomain.OtpVerificationResult.AUDIENCE);

        store.storeReceipt(receipt, destHash, policy.getReceiptTtlSeconds());
        audit.record(request.challengeId(), request.userId(), request.transactionId(), request.channel(),
                request.purpose(), masked, "VERIFIED", null, null, null);
        return receipt;
    }

    public void consumeVerificationResult(
            UUID receiptId, OtpPurpose expectedPurpose, UUID expectedUserId, UUID expectedTransactionId,
            OtpChannel channel, String destination) {
        String normalized = OtpCrypto.normalizeDestination(channel, destination);
        String masked = OtpCrypto.maskDestination(channel, normalized);
        String outcome = store.consumeReceipt(receiptId, expectedPurpose, expectedUserId, expectedTransactionId, channel, OtpCrypto.sha256Hex(normalized));
        if (!"CONSUMED".equals(outcome)) {
            audit.record(receiptId, expectedUserId, expectedTransactionId, channel,
                    expectedPurpose, masked, "REPLAY_BLOCKED", null, outcome, null);
            throw new OtpDomain.OtpException("RECEIPT_INVALID", "Verification receipt invalid");
        }
        audit.record(receiptId, expectedUserId, expectedTransactionId, channel,
                expectedPurpose, masked, "CONSUMED", null, null, null);
    }

    static void validateChannelPurpose(OtpChannel channel, OtpPurpose purpose) {
        if (purpose == OtpPurpose.EMAIL_VERIFICATION && channel != OtpChannel.EMAIL) {
            throw new IllegalArgumentException("EMAIL_VERIFICATION requires EMAIL channel");
        }
        if (purpose == OtpPurpose.MOBILE_VERIFICATION && channel == OtpChannel.EMAIL) {
            throw new IllegalArgumentException("MOBILE_VERIFICATION requires SMS or WHATSAPP channel");
        }
    }
}
