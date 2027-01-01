package com.suraj.groundly.query.platform.resilience;

import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

/**
 * Failures worth retrying and counting against a circuit breaker: the service could not be reached,
 * did not answer in time, or answered with a server error. A 4xx answer means the request was
 * wrong, so it is neither retried nor counted.
 */
public class RemoteCallFailure implements Predicate<Throwable> {

    @Override
    public boolean test(Throwable failure) {
        if (failure instanceof WebClientResponseException response) {
            return response.getStatusCode().is5xxServerError();
        }
        return failure instanceof WebClientRequestException || failure instanceof TimeoutException;
    }
}
