package com.suraj.groundly.query.platform.web;

import com.suraj.groundly.query.platform.PlatformConstants;
import io.micrometer.context.ContextRegistry;
import org.slf4j.MDC;
import org.springframework.context.annotation.Configuration;
import reactor.core.publisher.Hooks;

/**
 * Copies the correlation id from the Reactor context into the log context on whichever thread a
 * request continues, so every log line of the request carries it.
 */
@Configuration(proxyBeanMethods = false)
public class LogContextPropagation {

    public LogContextPropagation() {
        ContextRegistry.getInstance()
                .registerThreadLocalAccessor(
                        PlatformConstants.MDC_CORRELATION_ID,
                        () -> MDC.get(PlatformConstants.MDC_CORRELATION_ID),
                        value -> MDC.put(PlatformConstants.MDC_CORRELATION_ID, value),
                        () -> MDC.remove(PlatformConstants.MDC_CORRELATION_ID));
        Hooks.enableAutomaticContextPropagation();
    }
}
