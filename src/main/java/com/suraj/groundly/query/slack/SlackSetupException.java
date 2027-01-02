package com.suraj.groundly.query.slack;

/** The Slack app can't answer because of how it was set up, such as a revoked API key. */
public class SlackSetupException extends RuntimeException {

    public SlackSetupException(String message) {
        super(message);
    }

    public SlackSetupException(String message, Throwable cause) {
        super(message, cause);
    }
}
