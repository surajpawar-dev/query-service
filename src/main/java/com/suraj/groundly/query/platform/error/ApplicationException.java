package com.suraj.groundly.query.platform.error;

/** Base class for every error this service raises on purpose. */
public class ApplicationException extends RuntimeException {

    private final transient ApiErrorCode errorCode;

    public ApplicationException(ApiErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }

    public ApplicationException(ApiErrorCode errorCode, String detail, Throwable cause) {
        super(detail, cause);
        this.errorCode = errorCode;
    }

    public ApiErrorCode errorCode() {
        return errorCode;
    }
}
