package com.janaseva;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;

class EnvironmentGuardTest {
    @Test void productionRejectsIncompleteConfiguration() {
        var env = new MockEnvironment();
        assertThrows(IllegalStateException.class, () -> new EnvironmentGuard(env));
        env.setActiveProfiles("prod", "dev");
        assertThrows(IllegalStateException.class, () -> new EnvironmentGuard(env));
    }
    @Test void productionAcceptsOnlyVerifiedTransports() {
        var env = new MockEnvironment();
        env.setActiveProfiles("prod");
        for (String key : java.util.List.of("JANA_DB_PASSWORD", "JANA_MIGRATION_PASSWORD",
                "JANA_REDIS_PASSWORD", "JANA_PG_HOST", "JANA_DATABASE", "JANA_REDIS_HOST"))
            env.setProperty(key, "fixture");
        String url = "jdbc:postgresql://fixture:5432/fixture?sslmode=verify-full&connectTimeout=4&socketTimeout=10";
        env.setProperty("spring.datasource.url", url);
        env.setProperty("spring.data.redis.ssl.enabled", "true");
        assertDoesNotThrow(() -> new EnvironmentGuard(env));
        env.setProperty("spring.datasource.url", url + "&sslmode=disable");
        assertThrows(IllegalStateException.class, () -> new EnvironmentGuard(env));
        env.setProperty("spring.datasource.url", url);
        env.setProperty("spring.flyway.url", "jdbc:postgresql://fixture/db");
        assertThrows(IllegalStateException.class, () -> new EnvironmentGuard(env));
        env.setProperty("spring.flyway.url", url);
        env.setProperty("spring.data.redis.url", "redis://fixture");
        assertThrows(IllegalStateException.class, () -> new EnvironmentGuard(env));
    }
}
