package com.suraj.groundly.query.platform;

/** Names shared by the web, logging and messaging layers of this service. */
public final class PlatformConstants {

    public static final String CORRELATION_ID_HEADER = "X-Correlation-Id";
    public static final String MDC_CORRELATION_ID = "correlationId";
    public static final String MDC_USER_ID = "userId";
    public static final String PROBLEM_TYPE_PREFIX = "urn:groundly:problem:";
    public static final String PROBLEM_CODE = "code";
    public static final String PROBLEM_CORRELATION_ID = "correlationId";
    public static final String PROBLEM_TIMESTAMP = "timestamp";
    public static final String PROBLEM_ERRORS = "errors";
    public static final String AUDIT_LOGGER = "AUDIT";

    private PlatformConstants() {}
}
