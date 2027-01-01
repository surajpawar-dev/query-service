package com.suraj.groundly.query.platform.web;

import com.suraj.groundly.query.platform.PlatformConstants;
import org.slf4j.MDC;
import org.springframework.web.server.ServerWebExchange;

/** Reads the correlation id of the current request. */
public final class CorrelationIds {

    /** Exchange attribute that holds the id, for code that has the exchange at hand. */
    public static final String ATTRIBUTE = CorrelationIds.class.getName();

    private CorrelationIds() {}

    public static String of(ServerWebExchange exchange) {
        Object id = exchange.getAttribute(ATTRIBUTE);
        return id instanceof String value ? value : MDC.get(PlatformConstants.MDC_CORRELATION_ID);
    }
}
