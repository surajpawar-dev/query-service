package com.suraj.groundly.query.platform.resilience;

import java.util.function.Predicate;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Failures of a streamed call that happen before anything was streamed: the service could not be
 * reached or answered with a server error. A stream that breaks halfway is not matched, so a retry
 * never repeats tokens the caller already has.
 */
public class StreamStartFailure implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable failure) {
        if (failure instanceof WebClientResponseException response) {
            return response.getStatusCode().is5xxServerError();
        }
        return failure instanceof WebClientRequestException;
    }
}
