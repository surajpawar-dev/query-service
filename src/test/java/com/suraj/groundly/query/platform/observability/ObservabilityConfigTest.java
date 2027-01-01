package com.suraj.groundly.query.platform.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.observation.Observation;
import io.micrometer.observation.ObservationPredicate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.server.reactive.observation.ServerRequestObservationContext;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;

class ObservabilityConfigTest {

    private final ObservationPredicate predicate = new ObservabilityConfig().skipActuatorRequests();

    @Test
    void actuatorRequestsAreNotObserved() {
        assertThat(predicate.test("http.server.requests", request("/actuator/prometheus")))
                .isFalse();
    }

    @Test
    void apiRequestsAreObserved() {
        assertThat(predicate.test("http.server.requests", request("/api/v1/query/stream")))
                .isTrue();
    }

    @Test
    void otherObservationsAreKept() {
        assertThat(predicate.test("groundly.work", new Observation.Context())).isTrue();
    }

    private static ServerRequestObservationContext request(String path) {
        return new ServerRequestObservationContext(
                MockServerHttpRequest.get(path).build(), new MockServerHttpResponse(), Map.of());
    }
}
