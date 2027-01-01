package com.suraj.groundly.query.platform.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;

/** Errors every service shares. Each service adds its own codes in its own enum. */
public enum CommonErrorCode implements ApiErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "The request is not valid"),
    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "Sign in to continue"),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have access to this resource"),
    NOT_FOUND(HttpStatus.NOT_FOUND, "The resource was not found"),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "This method is not allowed here"),
    CONFLICT(HttpStatus.CONFLICT, "The request conflicts with the current state"),
    PAYLOAD_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "The request is too large"),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This content type is not supported"),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS, "Too many requests, try again later"),
    DEPENDENCY_UNAVAILABLE(
            HttpStatus.SERVICE_UNAVAILABLE, "A service this call needs is unavailable"),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side");

    private final HttpStatus status;
    private final String title;

    CommonErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }

    /** Picks the shared code that matches a status raised by the framework. */
    public static CommonErrorCode forStatus(HttpStatusCode status) {
        for (CommonErrorCode code : values()) {
            if (code.status.value() == status.value()) {
                return code;
            }
        }
        return status.is4xxClientError() ? VALIDATION_FAILED : INTERNAL_ERROR;
    }
}
