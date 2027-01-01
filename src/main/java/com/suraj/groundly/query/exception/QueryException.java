package com.suraj.groundly.query.exception;

import com.suraj.groundly.query.platform.error.ApplicationException;

/** A query failure that goes back to the caller with its code. */
public class QueryException extends ApplicationException {

    public QueryException(ErrorCode errorCode) {
        super(errorCode, errorCode.title());
    }

    public QueryException(ErrorCode errorCode, String detail) {
        super(errorCode, detail);
    }

    public QueryException(ErrorCode errorCode, Throwable cause) {
        super(errorCode, errorCode.title(), cause);
    }
}
