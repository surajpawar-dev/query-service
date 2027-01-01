package com.suraj.groundly.query.platform.error;

import com.suraj.groundly.query.platform.PlatformConstants;
import java.net.URI;
import java.time.Instant;
import java.util.Locale;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;

/** Builds RFC 7807 problem responses with the fields every service adds. */
public final class ProblemDetails {

    private ProblemDetails() {}

    public static ProblemDetail of(
            ApiErrorCode code, String detail, String instance, String correlationId) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setTitle(code.title());
        return enrich(problem, code.name(), instance, correlationId);
    }

    /** Adds the type, code, correlation id and time to a problem built elsewhere. */
    public static ProblemDetail enrich(
            ProblemDetail problem, String code, String instance, String correlationId) {
        problem.setType(typeOf(code));
        if (instance != null) {
            problem.setInstance(URI.create(instance));
        }
        problem.setProperty(PlatformConstants.PROBLEM_CODE, code);
        problem.setProperty(PlatformConstants.PROBLEM_TIMESTAMP, Instant.now().toString());
        if (correlationId != null) {
            problem.setProperty(PlatformConstants.PROBLEM_CORRELATION_ID, correlationId);
        }
        return problem;
    }

    public static String codeFor(HttpStatusCode status) {
        return CommonErrorCode.forStatus(status).name();
    }

    private static URI typeOf(String code) {
        return URI.create(
                PlatformConstants.PROBLEM_TYPE_PREFIX
                        + code.toLowerCase(Locale.ROOT).replace('_', '-'));
    }
}
