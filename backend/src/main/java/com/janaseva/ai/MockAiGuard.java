package com.janaseva.ai;

import com.janaseva.common.FeatureFlags;
import jakarta.annotation.PostConstruct;
import java.util.Arrays;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * Ensures MOCK AI mode can never silently activate in production.
 */
@Component
public class MockAiGuard {
    private final Environment env;
    private final FeatureFlags flags;

    public MockAiGuard(Environment env, FeatureFlags flags) {
        this.env = env;
        this.flags = flags;
    }

    @PostConstruct
    void validate() {
        var profiles = Arrays.asList(env.getActiveProfiles());
        boolean prod = !profiles.contains("test") && !profiles.contains("dev");
        if (prod && "MOCK".equals(flags.getRawAiMode())) {
            throw new IllegalStateException("MOCK AI mode cannot be enabled in production");
        }
    }
}
