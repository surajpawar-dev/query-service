package com.suraj.groundly.query.platform.resilience;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

class FailurePredicatesTest {

    private final RemoteCallFailure remote = new RemoteCallFailure();
    private final StreamStartFailure streamStart = new StreamStartFailure();

    @Test
    void serverErrorsAndConnectionFailuresCount() {
        assertThat(remote.test(response(503))).isTrue();
        assertThat(remote.test(connectionFailure())).isTrue();
        assertThat(remote.test(new TimeoutException())).isTrue();
        assertThat(streamStart.test(response(502))).isTrue();
        assertThat(streamStart.test(connectionFailure())).isTrue();
    }

    @Test
    void clientErrorsAndOtherFailuresDoNotCount() {
        assertThat(remote.test(response(404))).isFalse();
        assertThat(remote.test(new IllegalStateException())).isFalse();
        assertThat(streamStart.test(response(400))).isFalse();
        assertThat(streamStart.test(new TimeoutException())).isFalse();
    }

    private static WebClientResponseException response(int status) {
        return WebClientResponseException.create(status, "status", HttpHeaders.EMPTY, null, null);
    }

    private static WebClientRequestException connectionFailure() {
        return new WebClientRequestException(
                new java.io.IOException("refused"),
                HttpMethod.POST,
                URI.create("http://127.0.0.1:1"),
                HttpHeaders.EMPTY);
    }
}
