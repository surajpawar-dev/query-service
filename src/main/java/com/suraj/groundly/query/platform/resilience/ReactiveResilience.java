package com.suraj.groundly.query.platform.resilience;

import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.platform.error.CommonErrorCode;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import io.github.resilience4j.reactor.retry.RetryOperator;
import io.github.resilience4j.retry.RetryRegistry;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Wraps calls to other services in a retry around a circuit breaker, both named after the service
 * and configured under {@code resilience4j.*}. While a breaker is open, calls fail at once with
 * {@link CommonErrorCode#DEPENDENCY_UNAVAILABLE}.
 */
@Component
public class ReactiveResilience {

    private static final String UNAVAILABLE = "%s is unavailable, try again shortly";

    private final CircuitBreakerRegistry circuitBreakers;
    private final RetryRegistry retries;

    public ReactiveResilience(CircuitBreakerRegistry circuitBreakers, RetryRegistry retries) {
        this.circuitBreakers = circuitBreakers;
        this.retries = retries;
    }

    public <T> Mono<T> mono(String name, Mono<T> call) {
        return call.transformDeferred(
                        CircuitBreakerOperator.of(circuitBreakers.circuitBreaker(name)))
                .transformDeferred(RetryOperator.of(retries.retry(name)))
                .onErrorMap(
                        CallNotPermittedException.class, exception -> unavailable(name, exception));
    }

    /**
     * Wraps a stream. Configure retries for a stream only on errors raised before the first
     * element, such as a refused connection, or a retry would send the early elements twice.
     */
    public <T> Flux<T> flux(String name, Flux<T> call) {
        return call.transformDeferred(
                        CircuitBreakerOperator.of(circuitBreakers.circuitBreaker(name)))
                .transformDeferred(RetryOperator.of(retries.retry(name)))
                .onErrorMap(
                        CallNotPermittedException.class, exception -> unavailable(name, exception));
    }

    private static ApplicationException unavailable(String name, Throwable cause) {
        return new ApplicationException(
                CommonErrorCode.DEPENDENCY_UNAVAILABLE, UNAVAILABLE.formatted(name), cause);
    }
}
