package com.suraj.groundly.query.platform.error;

import org.springframework.http.HttpStatus;

/** An error this service can return, with its HTTP status and a short title. */
public interface ApiErrorCode {

    String name();

    HttpStatus status();

    String title();
}
