package com.janaseva.common;

import java.time.Clock;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

/**
 * Lightweight thread-safe circuit breaker and bounded retry executor for external/AI calls.
 */
public class ResilienceExecutor {
    public enum State { CLOSED, OPEN, HALF_OPEN }

    private final int failureThreshold;
    private final long openDurationMillis;
    private final Clock clock;
    private final AtomicReference<State> state = new AtomicReference<>(State.CLOSED);
    private final AtomicInteger failures = new AtomicInteger(0);
    private volatile Instant openedAt = Instant.EPOCH;

    public ResilienceExecutor(int failureThreshold, long openDurationMillis, Clock clock) {
        this.failureThreshold = Math.max(1, failureThreshold);
        this.openDurationMillis = Math.max(100, openDurationMillis);
        this.clock = clock;
    }

    public State state() {
        if (state.get() == State.OPEN && clock.instant().isAfter(openedAt.plusMillis(openDurationMillis))) {
            state.compareAndSet(State.OPEN, State.HALF_OPEN);
        }
        return state.get();
    }

    public <T> T executeWithRetry(int maxAttempts, Supplier<T> action, Supplier<T> fallback) {
        if (state() == State.OPEN) {
            return fallback.get();
        }
        int attempts = Math.max(1, Math.min(3, maxAttempts));
        for (int i = 0; i < attempts; i++) {
            try {
                T result = action.get();
                failures.set(0);
                state.set(State.CLOSED);
                return result;
            } catch (RuntimeException ex) {
                if (i == attempts - 1) {
                    if (failures.incrementAndGet() >= failureThreshold) {
                        openedAt = clock.instant();
                        state.set(State.OPEN);
                    }
                    return fallback.get();
                }
            }
        }
        return fallback.get();
    }

    public void reset() {
        failures.set(0);
        state.set(State.CLOSED);
        openedAt = Instant.EPOCH;
    }
}
