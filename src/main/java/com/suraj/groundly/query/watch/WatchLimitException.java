package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.platform.error.ApplicationException;

public class WatchLimitException extends ApplicationException {

    public WatchLimitException(int limit) {
        super(
                ErrorCode.WATCH_LIMIT_REACHED,
                "You can watch up to %d questions. Stop watching one to add another."
                        .formatted(limit));
    }
}
