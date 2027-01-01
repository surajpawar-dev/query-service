package com.suraj.groundly.query.platform.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.platform.error.CommonErrorCode;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.retry.RetryConfig;
import io.github.resilience4j.retry.RetryRegistry;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ReactiveResilienceTest {

    private static final String NAME = "downstream";

    private final CircuitBreakerRegistry breakers = CircuitBreakerRegistry.ofDefaults();
    private final RetryRegistry retries =
            RetryRegistry.of(
                    RetryConfig.custom()
                            .maxAttempts(3)
                            .waitDuration(Duration.ofMillis(1))
                            .retryOnException(new RemoteCallFailure())
                            .build());
    private final ReactiveResilience resilience = new ReactiveResilience(breakers, retries);

    @Test
    void retriesAMonoUntilItSucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        Mono<String> call =
                Mono.defer(
                        () ->
                                attempts.incrementAndGet() < 3
                                        ? Mono.error(new TimeoutException())
                                        : Mono.just("ok"));

        StepVerifier.create(resilience.mono(NAME, call)).expectNext("ok").verifyComplete();
        assertThat(attempts).hasValue(3);
    }

    @Test
    void anOpenBreakerAnswersThatTheServiceIsUnavailable() {
        breakers.circuitBreaker(NAME).transitionToOpenState();

        StepVerifier.create(resilience.mono(NAME, Mono.just("never")))
                .expectErrorSatisfies(
                        error ->
                                assertThat(error)
                                        .isInstanceOfSatisfying(
                                                ApplicationException.class,
                                                failure -> {
                                                    assertThat(failure.errorCode())
                                                            .isEqualTo(
                                                                    CommonErrorCode
                                                                            .DEPENDENCY_UNAVAILABLE);
                                                    assertThat(failure).hasMessageContaining(NAME);
                                                }))
                .verify();
    }

    @Test
    void anOpenBreakerAlsoStopsAStream() {
        breakers.circuitBreaker(NAME).transitionToOpenState();

        StepVerifier.create(resilience.flux(NAME, Flux.just("a", "b")))
                .expectError(ApplicationException.class)
                .verify();
    }

    @Test
    void aHealthyStreamPassesThrough() {
        StepVerifier.create(resilience.flux(NAME, Flux.just("a", "b")))
                .expectNext("a", "b")
                .verifyComplete();
    }
}
