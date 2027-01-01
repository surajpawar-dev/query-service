package com.suraj.groundly.query.platform.web;

import com.suraj.groundly.query.platform.PlatformConstants;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import org.springframework.web.server.WebFilter;
import org.springframework.web.server.WebFilterChain;
import reactor.core.publisher.Mono;

/**
 * Gives every request a correlation id, taken from the caller when it is well formed. The id goes
 * in the response, the exchange and the Reactor context, from which the log context is filled on
 * every thread the request runs on.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class CorrelationIdFilter implements WebFilter {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9._-]{1,64}");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, WebFilterChain chain) {
        String correlationId =
                resolve(
                        exchange.getRequest()
                                .getHeaders()
                                .getFirst(PlatformConstants.CORRELATION_ID_HEADER));
        exchange.getAttributes().put(CorrelationIds.ATTRIBUTE, correlationId);
        exchange.getResponse()
                .getHeaders()
                .set(PlatformConstants.CORRELATION_ID_HEADER, correlationId);
        return chain.filter(exchange)
                .contextWrite(
                        context ->
                                context.put(PlatformConstants.MDC_CORRELATION_ID, correlationId));
    }

    /** Returns the caller's id when it is safe to log, otherwise a new one. */
    static String resolve(String header) {
        return header != null && SAFE_ID.matcher(header).matches()
                ? header
                : UUID.randomUUID().toString();
    }
}
