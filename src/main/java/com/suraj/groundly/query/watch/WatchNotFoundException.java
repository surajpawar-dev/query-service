package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.platform.error.ApplicationException;
import java.util.UUID;

public class WatchNotFoundException extends ApplicationException {

    public WatchNotFoundException(UUID id) {
        super(ErrorCode.WATCH_NOT_FOUND, "Watched question not found: " + id);
    }
}
