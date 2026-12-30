package com.janaseva.auth.otp;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Atomic Redis 7 storage for keyed OTP challenge digests and single-use verification receipts.
 * Fails closed on any Redis outage; never stores plaintext OTPs.
 */
@Component
public class RedisOtpStore {
    private static final String CHALLENGE_PREFIX = "otp:challenge:";
    private static final String ACTIVE_PREFIX = "otp:active:";
    private static final String RECEIPT_PREFIX = "otp:receipt:";

    private static final DefaultRedisScript<String> STORE_CHALLENGE = new DefaultRedisScript<>("""
        local oldId = redis.call('GET', KEYS[2])
        if oldId then
            local oldKey = ARGV[11] .. oldId
            if redis.call('EXISTS', oldKey) == 1 then
                local st = redis.call('HGET', oldKey, 'status')
                if st == 'PENDING' then
                    redis.call('HSET', oldKey, 'status', 'REPLACED')
                end
            end
        end
        redis.call('HSET', KEYS[1],
            'digest', ARGV[1],
            'purpose', ARGV[2],
            'channel', ARGV[3],
            'destHash', ARGV[4],
            'userId', ARGV[5],
            'transactionId', ARGV[6],
            'expiresAt', ARGV[7],
            'maxAttempts', ARGV[8],
            'attempts', '0',
            'status', 'PENDING')
        redis.call('EXPIRE', KEYS[1], tonumber(ARGV[9]))
        redis.call('SET', KEYS[2], ARGV[10], 'EX', tonumber(ARGV[9]))
        return 'OK'
        """, String.class);

    private static final DefaultRedisScript<String> VERIFY_CHALLENGE = new DefaultRedisScript<>("""
        if redis.call('EXISTS', KEYS[1]) == 0 then return 'MISSING' end
        local status = redis.call('HGET', KEYS[1], 'status')
        if status ~= 'PENDING' then return 'NOT_PENDING:' .. tostring(status) end
        local exp = tonumber(redis.call('HGET', KEYS[1], 'expiresAt'))
        local now = tonumber(ARGV[7])
        if not exp or now >= exp then
            redis.call('HSET', KEYS[1], 'status', 'EXPIRED')
            return 'EXPIRED'
        end
        if redis.call('HGET', KEYS[1], 'purpose') ~= ARGV[2]
           or redis.call('HGET', KEYS[1], 'channel') ~= ARGV[3]
           or redis.call('HGET', KEYS[1], 'destHash') ~= ARGV[4]
           or redis.call('HGET', KEYS[1], 'userId') ~= ARGV[5]
           or redis.call('HGET', KEYS[1], 'transactionId') ~= ARGV[6] then
            return 'SCOPE_MISMATCH'
        end
        local attempts = tonumber(redis.call('HGET', KEYS[1], 'attempts'))
        local maxAttempts = tonumber(redis.call('HGET', KEYS[1], 'maxAttempts'))
        if attempts >= maxAttempts then
            redis.call('HSET', KEYS[1], 'status', 'LOCKED')
            return 'LOCKED'
        end
        attempts = redis.call('HINCRBY', KEYS[1], 'attempts', 1)
        local storedDigest = redis.call('HGET', KEYS[1], 'digest')
        if storedDigest == ARGV[1] then
            redis.call('HSET', KEYS[1], 'status', 'VERIFIED')
            redis.call('DEL', KEYS[2])
            return 'VERIFIED'
        end
        if attempts >= maxAttempts then
            redis.call('HSET', KEYS[1], 'status', 'LOCKED')
            return 'LOCKED'
        end
        return 'MISMATCH'
        """, String.class);

    private static final DefaultRedisScript<String> STORE_RECEIPT = new DefaultRedisScript<>("""
        redis.call('HSET', KEYS[1],
            'challengeId', ARGV[1],
            'userId', ARGV[2],
            'transactionId', ARGV[3],
            'channel', ARGV[4],
            'purpose', ARGV[5],
            'destHash', ARGV[6],
            'expiresAt', ARGV[7],
            'audience', ARGV[8])
        redis.call('EXPIRE', KEYS[1], tonumber(ARGV[9]))
        return 'OK'
        """, String.class);

    private static final DefaultRedisScript<String> CONSUME_RECEIPT = new DefaultRedisScript<>("""
        if redis.call('EXISTS', KEYS[1]) == 0 then return 'MISSING' end
        local exp = tonumber(redis.call('HGET', KEYS[1], 'expiresAt'))
        local now = tonumber(ARGV[5])
        if not exp or now >= exp then
            redis.call('DEL', KEYS[1])
            return 'EXPIRED'
        end
        if redis.call('HGET', KEYS[1], 'purpose') ~= ARGV[1]
           or redis.call('HGET', KEYS[1], 'userId') ~= ARGV[2]
           or redis.call('HGET', KEYS[1], 'transactionId') ~= ARGV[3]
           or redis.call('HGET', KEYS[1], 'audience') ~= ARGV[4]
           or redis.call('HGET', KEYS[1], 'channel') ~= ARGV[6]
           or redis.call('HGET', KEYS[1], 'destHash') ~= ARGV[7] then
            return 'SCOPE_MISMATCH'
        end
        redis.call('DEL', KEYS[1])
        return 'CONSUMED'
        """, String.class);

    private final StringRedisTemplate redis;
    private final Clock clock;

    public RedisOtpStore(StringRedisTemplate redis, Clock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    public void storeChallenge(
            UUID challengeId,
            String digest,
            OtpPurpose purpose,
            OtpChannel channel,
            String destHash,
            UUID userId,
            UUID transactionId,
            Instant expiresAt,
            int maxAttempts,
            int ttlSeconds) {
        String challengeKey = CHALLENGE_PREFIX + challengeId;
        String activeKey = ACTIVE_PREFIX + purpose.name() + ":" + channel.name() + ":" + destHash;
        try {
            redis.execute(STORE_CHALLENGE, List.of(challengeKey, activeKey),
                    digest,
                    purpose.name(),
                    channel.name(),
                    destHash,
                    userId == null ? "" : userId.toString(),
                    transactionId.toString(),
                    Long.toString(expiresAt.toEpochMilli()),
                    Integer.toString(maxAttempts),
                    Integer.toString(ttlSeconds),
                    challengeId.toString(),
                    CHALLENGE_PREFIX);
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_STORAGE_UNAVAILABLE", "OTP storage unavailable");
        }
    }

    public String verifyAndConsume(
            UUID challengeId,
            String candidateDigest,
            OtpPurpose purpose,
            OtpChannel channel,
            String destHash,
            UUID userId,
            UUID transactionId) {
        String challengeKey = CHALLENGE_PREFIX + challengeId;
        String activeKey = ACTIVE_PREFIX + purpose.name() + ":" + channel.name() + ":" + destHash;
        try {
            String result = redis.execute(VERIFY_CHALLENGE, List.of(challengeKey, activeKey),
                    candidateDigest,
                    purpose.name(),
                    channel.name(),
                    destHash,
                    userId == null ? "" : userId.toString(),
                    transactionId.toString(),
                    Long.toString(clock.instant().toEpochMilli()));
            return result == null ? "MISSING" : result;
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_STORAGE_UNAVAILABLE", "OTP storage unavailable");
        }
    }

    public void storeReceipt(OtpDomain.OtpVerificationResult receipt, String destHash, int ttlSeconds) {
        String key = RECEIPT_PREFIX + receipt.receiptId();
        try {
            redis.execute(STORE_RECEIPT, List.of(key),
                    receipt.challengeId().toString(),
                    receipt.userId() == null ? "" : receipt.userId().toString(),
                    receipt.transactionId().toString(),
                    receipt.channel().name(),
                    receipt.purpose().name(),
                    destHash,
                    Long.toString(receipt.expiresAt().toEpochMilli()),
                    receipt.audience(),
                    Integer.toString(ttlSeconds));
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_STORAGE_UNAVAILABLE", "OTP storage unavailable");
        }
    }

    public String consumeReceipt(UUID receiptId, OtpPurpose expectedPurpose, UUID expectedUserId, UUID expectedTransactionId, OtpChannel channel, String destHash) {
        String key = RECEIPT_PREFIX + receiptId;
        try {
            String result = redis.execute(CONSUME_RECEIPT, List.of(key),
                    expectedPurpose.name(),
                    expectedUserId == null ? "" : expectedUserId.toString(),
                    expectedTransactionId.toString(),
                    OtpDomain.OtpVerificationResult.AUDIENCE,
                    Long.toString(clock.instant().toEpochMilli()), channel.name(), destHash);
            return result == null ? "MISSING" : result;
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_STORAGE_UNAVAILABLE", "OTP storage unavailable");
        }
    }
}
