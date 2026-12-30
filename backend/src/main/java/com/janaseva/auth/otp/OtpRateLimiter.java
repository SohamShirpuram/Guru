package com.janaseva.auth.otp;

import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

/**
 * Distributed Redis 7 rate limiter for OTP sends and aggregate verification attempts.
 * Fails closed on Redis outage and enforces cross-channel/cross-purpose limits.
 */
@Component
public class OtpRateLimiter {
    private static final int HOUR_SECONDS = 3600;

    private static final DefaultRedisScript<String> CHECK_SEND = new DefaultRedisScript<>("""
        if redis.call('EXISTS', KEYS[1]) == 1 then return 'COOLDOWN' end
        local destCount = tonumber(redis.call('GET', KEYS[2]) or '0')
        if destCount >= tonumber(ARGV[2]) then return 'DEST_LIMIT' end
        local ipCount = tonumber(redis.call('GET', KEYS[3]) or '0')
        if ipCount >= tonumber(ARGV[3]) then return 'IP_LIMIT' end
        local budgetCount = tonumber(redis.call('GET', KEYS[4]) or '0')
        if budgetCount >= tonumber(ARGV[4]) then return 'BUDGET_LIMIT' end
        if ARGV[6] ~= '' then
            local acctCount = tonumber(redis.call('GET', KEYS[5]) or '0')
            if acctCount >= tonumber(ARGV[2]) then return 'ACCT_LIMIT' end
        end

        redis.call('SET', KEYS[1], '1', 'EX', tonumber(ARGV[1]))
        local d = redis.call('INCR', KEYS[2])
        if d == 1 then redis.call('EXPIRE', KEYS[2], tonumber(ARGV[5])) end
        local ip = redis.call('INCR', KEYS[3])
        if ip == 1 then redis.call('EXPIRE', KEYS[3], tonumber(ARGV[5])) end
        local b = redis.call('INCR', KEYS[4])
        if b == 1 then redis.call('EXPIRE', KEYS[4], tonumber(ARGV[5])) end
        if ARGV[6] ~= '' then
            local a = redis.call('INCR', KEYS[5])
            if a == 1 then redis.call('EXPIRE', KEYS[5], tonumber(ARGV[5])) end
        end
        return 'OK'
        """, String.class);

    private static final DefaultRedisScript<String> CHECK_VERIFY = new DefaultRedisScript<>("""
        local dv = tonumber(redis.call('GET', KEYS[1]) or '0')
        if dv >= tonumber(ARGV[1]) then return 'VERIFY_DEST_LIMIT' end
        if ARGV[3] ~= '' then
            local av = tonumber(redis.call('GET', KEYS[2]) or '0')
            if av >= tonumber(ARGV[1]) then return 'VERIFY_ACCT_LIMIT' end
        end
        local d = redis.call('INCR', KEYS[1])
        if d == 1 then redis.call('EXPIRE', KEYS[1], tonumber(ARGV[2])) end
        if ARGV[3] ~= '' then
            local a = redis.call('INCR', KEYS[2])
            if a == 1 then redis.call('EXPIRE', KEYS[2], tonumber(ARGV[2])) end
        end
        return 'OK'
        """, String.class);

    private final StringRedisTemplate redis;
    private final OtpPolicy policy;

    public OtpRateLimiter(StringRedisTemplate redis, OtpPolicy policy) {
        this.redis = redis;
        this.policy = policy;
    }

    public void checkAndRecordSend(OtpPurpose purpose, OtpChannel channel, String destHash, UUID userId, String clientIpHash) {
        String cdKey = "otp:cd:" + purpose.name() + ":" + channel.name() + ":" + destHash;
        String destKey = "otp:rl:dest:" + destHash;
        String ipKey = "otp:rl:ip:" + clientIpHash;
        String budgetKey = "otp:rl:budget:" + channel.name();
        String acctKey = userId == null ? "otp:rl:acct:none" : "otp:rl:acct:" + userId;
        try {
            String res = redis.execute(CHECK_SEND,
                    List.of(cdKey, destKey, ipKey, budgetKey, acctKey),
                    Integer.toString(policy.getResendCooldownSeconds()),
                    Integer.toString(policy.getMaxSendsPerHour()),
                    Integer.toString(policy.getMaxSendsPerHour() * 4),
                    Integer.toString(policy.getGlobalChannelBudgetPerHour()),
                    Integer.toString(HOUR_SECONDS),
                    userId == null ? "" : userId.toString());
            if (!"OK".equals(res)) {
                throw new OtpDomain.OtpException("RATE_LIMITED", "OTP rate limit exceeded: " + res);
            }
        } catch (OtpDomain.OtpException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_RATE_LIMIT_UNAVAILABLE", "Rate limiter unavailable");
        }
    }

    public void checkAndRecordVerify(String destHash, UUID userId) {
        String destKey = "otp:rl:vdest:" + destHash;
        String acctKey = userId == null ? "otp:rl:vacct:none" : "otp:rl:vacct:" + userId;
        try {
            String res = redis.execute(CHECK_VERIFY,
                    List.of(destKey, acctKey),
                    Integer.toString(policy.getMaxVerifyPerHour()),
                    Integer.toString(HOUR_SECONDS),
                    userId == null ? "" : userId.toString());
            if (!"OK".equals(res)) {
                throw new OtpDomain.OtpException("VERIFY_RATE_LIMITED", "Verification rate limit exceeded");
            }
        } catch (OtpDomain.OtpException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw new OtpDomain.OtpException("OTP_RATE_LIMIT_UNAVAILABLE", "Rate limiter unavailable");
        }
    }
}
