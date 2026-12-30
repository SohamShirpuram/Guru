package com.janaseva;

import java.util.Arrays;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

@Configuration(proxyBeanMethods = false)
class EnvironmentGuard {
    EnvironmentGuard(Environment env) {
        var profiles = Arrays.asList(env.getActiveProfiles());
        if (profiles.equals(java.util.List.of("test")) &&
                getClass().getResource("/application-test.yml") != null) return;
        boolean dev = profiles.equals(java.util.List.of("dev"));
        if (!dev && !profiles.isEmpty() && !profiles.equals(java.util.List.of("prod")))
            throw new IllegalStateException("Invalid deployment profile");
        requireOneOf(env, "JANA_DB_PASSWORD");
        requireOneOf(env, "JANA_MIGRATION_PASSWORD", "JANA_DB_PASSWORD");
        requireOneOf(env, "SPRING_DATA_REDIS_PASSWORD", "JANA_REDIS_PASSWORD");
        if (!dev) {
            requireOneOf(env, "JANA_PG_HOST");
            requireOneOf(env, "JANA_DATABASE");
            requireOneOf(env, "SPRING_DATA_REDIS_HOST", "JANA_REDIS_HOST");
            String url = env.getRequiredProperty("spring.datasource.url");
            if (!url.matches("jdbc:postgresql://[A-Za-z0-9.-]+:[0-9]{1,5}/[A-Za-z0-9_-]+[?]sslmode=verify-full&connectTimeout=4&socketTimeout=10")
                    || !url.equals(env.getProperty("spring.flyway.url", url))
                    || env.containsProperty("spring.data.redis.url")
                    || !env.getRequiredProperty("spring.data.redis.ssl.enabled", Boolean.class))
                throw new IllegalStateException("TLS required");
        }
    }

    private static void requireOneOf(Environment env, String... keys) {
        for (var key : keys)
            if (!env.getProperty(key, "").isBlank()) return;
        throw new IllegalStateException("Missing " + keys[0]);
    }
}
