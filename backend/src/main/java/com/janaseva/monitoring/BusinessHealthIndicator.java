package com.janaseva.monitoring;

import com.janaseva.common.FeatureFlags;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.stereotype.Component;

@Component("businessFoundation")
public class BusinessHealthIndicator implements HealthIndicator {
    private final FeatureFlags flags;
    private final Counter businessErrors;

    public BusinessHealthIndicator(FeatureFlags flags, MeterRegistry registry) {
        this.flags = flags;
        this.businessErrors = registry.counter("jana.business.errors");
    }

    public void recordError() {
        businessErrors.increment();
    }

    @Override
    public Health health() {
        return Health.up()
                .withDetail("aiMode", flags.getAiMode())
                .withDetail("businessApiEnabled", flags.isBusinessApiEnabled())
                .build();
    }
}
