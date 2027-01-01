package com.suraj.groundly.query.platform.aop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.suraj.groundly.query.platform.config.PlatformProperties;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class LoggingAspectTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();
    private final Worker worker = proxy(new Worker());

    @Test
    void timesAMonoWhenItCompletes() {
        StepVerifier.create(worker.mono()).expectNext("done").verifyComplete();

        assertThat(count("mono", "success")).isEqualTo(1);
    }

    @Test
    void timesAFailingStream() {
        StepVerifier.create(worker.failingFlux()).expectError(IllegalStateException.class).verify();

        assertThat(count("failingFlux", "failure")).isEqualTo(1);
    }

    @Test
    void timesACancelledStream() {
        StepVerifier.create(worker.endlessFlux()).expectNext(0L).thenCancel().verify();

        assertThat(count("endlessFlux", "cancelled")).isEqualTo(1);
    }

    @Test
    void timesPlainCallsAndFailures() {
        assertThat(worker.plain()).isEqualTo(2);
        assertThatThrownBy(worker::fails).isInstanceOf(IllegalArgumentException.class);

        assertThat(count("plain", "success")).isEqualTo(1);
        assertThat(count("fails", "failure")).isEqualTo(1);
    }

    private long count(String method, String outcome) {
        return registry.get(LoggingAspect.TIMER_NAME)
                .tag("method", method)
                .tag("outcome", outcome)
                .timer()
                .count();
    }

    private Worker proxy(Worker target) {
        AspectJProxyFactory factory = new AspectJProxyFactory(target);
        factory.setProxyTargetClass(true);
        factory.addAspect(
                new LoggingAspect(
                        registry,
                        new PlatformProperties(
                                new PlatformProperties.Logging(true, Duration.ZERO), null, null)));
        return factory.getProxy();
    }

    @Monitored
    static class Worker {

        public Mono<String> mono() {
            return Mono.just("done");
        }

        public Flux<String> failingFlux() {
            return Flux.error(new IllegalStateException("broken"));
        }

        public Flux<Long> endlessFlux() {
            return Flux.interval(Duration.ofMillis(1));
        }

        public int plain() {
            return 2;
        }

        public void fails() {
            throw new IllegalArgumentException("no");
        }
    }
}
