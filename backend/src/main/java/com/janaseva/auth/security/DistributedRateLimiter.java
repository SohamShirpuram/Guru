package com.janaseva.auth.security;

import com.janaseva.common.BusinessException;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Phase 8: Atomic Redis Lua distributed rate limiter with explicit fail-closed/fail-open policies.
 */
@Component
public class DistributedRateLimiter {
    public enum Category {
        AUTH_LOGIN(true), OTP_SEND(true), OTP_VERIFY(true), PASSWORD_RESET(true),
        MFA_VERIFY(true), GRIEVANCE_SUBMIT(true), DOCUMENT_UPLOAD(true),
        DOCUMENT_DOWNLOAD(false), SEARCH(false), AI_REQUEST(true), ADMIN_OP(true);

        public final boolean failClosed;
        Category(boolean failClosed) { this.failClosed = failClosed; }
    }

    private static final DefaultRedisScript<Long> WINDOW = new DefaultRedisScript<>("""
        local n = redis.call('INCR', KEYS[1])
        if n == 1 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end
        return n
        """, Long.class);

    private final StringRedisTemplate redis;

    public DistributedRateLimiter(StringRedisTemplate redis) {
        this.redis = redis;
    }

    public void check(Category category, String keySuffix, int maxRequests, int windowSeconds) {
        String key = "rl:" + category.name().toLowerCase() + ":" + keySuffix;
        try {
            Long count = redis.execute(WINDOW, List.of(key), Integer.toString(windowSeconds));
            if (count != null && count > maxRequests) {
                throw new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMIT_EXCEEDED",
                        "Too many requests; retry after " + windowSeconds + " seconds");
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            if (category.failClosed) {
                throw new BusinessException(HttpStatus.SERVICE_UNAVAILABLE, "RATE_LIMITER_UNAVAILABLE",
                        "Security rate limiter unavailable");
            }
        }
    }
}
