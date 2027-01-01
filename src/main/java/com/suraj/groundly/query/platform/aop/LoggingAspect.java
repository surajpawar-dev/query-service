package com.suraj.groundly.query.platform.aop;

import com.suraj.groundly.query.platform.config.PlatformProperties;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.time.Duration;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.publisher.SignalType;

/**
 * Times controllers, services and classes marked {@link Monitored}, logs slow calls and failures,
 * and records a timer per method. A method that returns a {@link Mono} or {@link Flux} is timed
 * from subscription until it completes, fails or is cancelled. Arguments and return values are
 * never logged.
 */
@Aspect
@Component
@ConditionalOnProperty(
        prefix = "platform.logging",
        name = "aspect-enabled",
        havingValue = "true",
        matchIfMissing = true)
public class LoggingAspect {

    static final String TIMER_NAME = "groundly.method.calls";
    private static final String TAG_CLASS = "class";
    private static final String TAG_METHOD = "method";
    private static final String TAG_OUTCOME = "outcome";
    private static final String SUCCESS = "success";
    private static final String FAILURE = "failure";
    private static final String CANCELLED = "cancelled";
    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    private final MeterRegistry meterRegistry;
    private final Duration slowThreshold;

    public LoggingAspect(MeterRegistry meterRegistry, PlatformProperties properties) {
        this.meterRegistry = meterRegistry;
        this.slowThreshold = properties.logging().slowThreshold();
    }

    @Pointcut(
            "within(com.suraj.groundly.query..*)"
                    + " && (@within(org.springframework.web.bind.annotation.RestController)"
                    + " || @within(org.springframework.stereotype.Service)"
                    + " || @within(com.suraj.groundly.query.platform.aop.Monitored))")
    void monitoredBeans() {
        // pointcut only
    }

    @Around("monitoredBeans() && execution(public * *(..))")
    public Object time(ProceedingJoinPoint joinPoint) throws Throwable {
        String type = joinPoint.getSignature().getDeclaringType().getSimpleName();
        String method = joinPoint.getSignature().getName();
        long start = System.nanoTime();
        Object result;
        try {
            result = joinPoint.proceed();
        } catch (Exception | Error failure) {
            recordCall(type, method, FAILURE, System.nanoTime() - start);
            throw failure;
        }
        if (result instanceof Mono<?> mono) {
            return Mono.defer(
                    () -> {
                        long subscribed = System.nanoTime();
                        return mono.doFinally(
                                signal ->
                                        recordCall(
                                                type, method, outcome(signal), since(subscribed)));
                    });
        }
        if (result instanceof Flux<?> flux) {
            return Flux.defer(
                    () -> {
                        long subscribed = System.nanoTime();
                        return flux.doFinally(
                                signal ->
                                        recordCall(
                                                type, method, outcome(signal), since(subscribed)));
                    });
        }
        recordCall(type, method, SUCCESS, System.nanoTime() - start);
        return result;
    }

    private static long since(long start) {
        return System.nanoTime() - start;
    }

    private static String outcome(SignalType signal) {
        return switch (signal) {
            case ON_ERROR -> FAILURE;
            case CANCEL -> CANCELLED;
            default -> SUCCESS;
        };
    }

    private void recordCall(String type, String method, String outcome, long elapsedNanos) {
        Timer.builder(TIMER_NAME)
                .tag(TAG_CLASS, type)
                .tag(TAG_METHOD, method)
                .tag(TAG_OUTCOME, outcome)
                .register(meterRegistry)
                .record(Duration.ofNanos(elapsedNanos));
        long millis = Duration.ofNanos(elapsedNanos).toMillis();
        if (millis >= slowThreshold.toMillis()) {
            log.warn("Slow call: {}.{} took {} ms ({})", type, method, millis, outcome);
        } else if (log.isDebugEnabled()) {
            log.debug("Call finished: {}.{} took {} ms ({})", type, method, millis, outcome);
        }
    }
}
