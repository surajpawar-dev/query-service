package com.suraj.groundly.query.support;

import com.suraj.groundly.query.platform.resilience.ReactiveResilience;
import com.suraj.groundly.query.platform.resilience.RemoteCallFailure;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import java.time.Duration;

/** Retries and breakers for unit tests: fast, with fresh state each time. */
public final class TestResilience {

    private TestResilience() {}

    public static ReactiveResilience withRetries(int maxAttempts) {
        RetryConfig retry =
                RetryConfig.custom()
                        .maxAttempts(maxAttempts)
                        .waitDuration(Duration.ofMillis(1))
                        .retryOnException(new RemoteCallFailure())
                        .build();
        CircuitBreakerConfig breaker =
                CircuitBreakerConfig.custom()
                        .minimumNumberOfCalls(100)
                        .recordException(new RemoteCallFailure())
                        .build();
        return new ReactiveResilience(CircuitBreakerRegistry.of(breaker), RetryRegistry.of(retry));
    }

    public static ReactiveResilience noRetries() {
        return withRetries(1);
    }
}
