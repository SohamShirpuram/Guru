package com.janaseva.auth.rbac;

import java.util.List;
import java.util.UUID;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
class RefreshLimit {
    private final StringRedisTemplate redis;
    private static final DefaultRedisScript<Long> COUNTER = new DefaultRedisScript<>("""
        local n=redis.call('INCR',KEYS[1])
        if n==1 then redis.call('EXPIRE',KEYS[1],ARGV[1]) end
        return n
        """,Long.class);

    RefreshLimit(StringRedisTemplate redis) { this.redis=redis; }

    boolean allow(UUID session) {
        try { return increment(session,60)<=30; }
        catch (RuntimeException unavailable) { return false; }
    }

    long increment(UUID session, int seconds) {
        return redis.execute(COUNTER,List.of("refresh:"+session),Integer.toString(seconds));
    }
}
