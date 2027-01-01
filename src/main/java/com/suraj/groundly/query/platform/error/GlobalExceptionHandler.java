package com.suraj.groundly.query.platform.error;

import com.suraj.groundly.query.platform.PlatformConstants;
import com.suraj.groundly.query.platform.web.CorrelationIds;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.reactive.result.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * Turns every error into an RFC 7807 problem response with a stable {@code code}, the correlation
 * id and the time. Client errors are logged as warnings without a stack trace, server errors as
 * errors with one. Messages of unexpected errors never reach the caller.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String FIELD = "field";
    private static final String MESSAGE = "message";

    @ExceptionHandler(ApplicationException.class)
    ResponseEntity<ProblemDetail> handleApplication(
            ApplicationException exception, ServerWebExchange exchange) {
        ApiErrorCode code = exception.errorCode();
        String codeName = code.name();
        String path = pathOf(exchange);
        if (code.status().is5xxServerError()) {
            log.error("Request failed: code={} path={}", codeName, path, exception);
        } else {
            String reason = exception.getMessage();
            log.warn("Request rejected: code={} path={} reason={}", codeName, path, reason);
        }
        return respond(exchange, code, exception.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleAccessDenied(ServerWebExchange exchange) {
        return respond(exchange, CommonErrorCode.FORBIDDEN, CommonErrorCode.FORBIDDEN.title());
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthentication(ServerWebExchange exchange) {
        return respond(
                exchange, CommonErrorCode.UNAUTHORIZED, CommonErrorCode.UNAUTHORIZED.title());
    }

    /** A request parameter outside its limits, such as a blank search or a page size of 0. */
    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<ProblemDetail> handleConstraintViolation(
            ConstraintViolationException exception, ServerWebExchange exchange) {
        String detail =
                exception.getConstraintViolations().stream()
                        .findFirst()
                        .map(GlobalExceptionHandler::describe)
                        .orElse(CommonErrorCode.VALIDATION_FAILED.title());
        log.warn(
                "Request rejected: code={} path={} reason={}",
                CommonErrorCode.VALIDATION_FAILED.name(),
                pathOf(exchange),
                detail);
        return respond(exchange, CommonErrorCode.VALIDATION_FAILED, detail);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(
            Exception exception, ServerWebExchange exchange) {
        String path = pathOf(exchange);
        log.error("Unexpected failure: path={}", path, exception);
        return respond(
                exchange, CommonErrorCode.INTERNAL_ERROR, CommonErrorCode.INTERNAL_ERROR.title());
    }

    @Override
    protected Mono<ResponseEntity<Object>> handleWebExchangeBindException(
            WebExchangeBindException exception,
            HttpHeaders headers,
            HttpStatusCode status,
            ServerWebExchange exchange) {
        List<Map<String, String>> errors =
                exception.getFieldErrors().stream().map(GlobalExceptionHandler::toError).toList();
        ProblemDetail problem = exception.getBody();
        problem.setDetail(
                errors.isEmpty()
                        ? CommonErrorCode.VALIDATION_FAILED.title()
                        : errors.getFirst().get(FIELD) + " " + errors.getFirst().get(MESSAGE));
        problem.setProperty(PlatformConstants.PROBLEM_ERRORS, errors);
        return handleExceptionInternal(exception, problem, headers, status, exchange);
    }

    /** Adds the shared fields to the problems Spring WebFlux builds for its own errors. */
    @Override
    protected Mono<ResponseEntity<Object>> createResponseEntity(
            @Nullable Object body,
            @Nullable HttpHeaders headers,
            HttpStatusCode statusCode,
            ServerWebExchange exchange) {
        if (body instanceof ProblemDetail problem) {
            String code =
                    statusCode.value() == CommonErrorCode.VALIDATION_FAILED.status().value()
                            ? CommonErrorCode.VALIDATION_FAILED.name()
                            : ProblemDetails.codeFor(statusCode);
            String path = pathOf(exchange);
            String reason = problem.getDetail();
            ProblemDetails.enrich(problem, code, path, CorrelationIds.of(exchange));
            log.warn("Request rejected: code={} path={} reason={}", code, path, reason);
            HttpHeaders problemHeaders = new HttpHeaders();
            if (headers != null) {
                problemHeaders.putAll(headers);
            }
            problemHeaders.setContentType(MediaType.APPLICATION_PROBLEM_JSON);
            return super.createResponseEntity(body, problemHeaders, statusCode, exchange);
        }
        return super.createResponseEntity(body, headers, statusCode, exchange);
    }

    private static String describe(ConstraintViolation<?> violation) {
        String path = violation.getPropertyPath().toString();
        String field = path.substring(path.lastIndexOf('.') + 1);
        return field + " " + violation.getMessage();
    }

    private static Map<String, String> toError(FieldError error) {
        return Map.of(FIELD, error.getField(), MESSAGE, String.valueOf(error.getDefaultMessage()));
    }

    private static String pathOf(ServerWebExchange exchange) {
        return exchange.getRequest().getPath().value();
    }

    private static ResponseEntity<ProblemDetail> respond(
            ServerWebExchange exchange, ApiErrorCode code, String detail) {
        ProblemDetail problem =
                ProblemDetails.of(code, detail, pathOf(exchange), CorrelationIds.of(exchange));
        return ResponseEntity.status(problem.getStatus())
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .body(problem);
    }
}
