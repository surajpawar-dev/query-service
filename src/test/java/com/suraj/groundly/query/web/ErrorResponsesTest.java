package com.suraj.groundly.query.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.platform.PlatformConstants;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Every failure answers in the same problem format, with the caller's correlation id. */
@SpringBootTest(properties = {"security.jwt.enabled=false", "app.query.max-question-length=20"})
@AutoConfigureWebTestClient
class ErrorResponsesTest extends PostgresSupport {

    private static final String STREAM = "/api/v1/query/stream";

    @Autowired private WebTestClient client;
    @MockitoBean private QueryOrchestrationService service;

    @Test
    void aMissingQuestionIsAValidationProblem() {
        client.post()
                .uri(STREAM)
                .header(PlatformConstants.CORRELATION_ID_HEADER, "req-1")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectHeader()
                .valueEquals(PlatformConstants.CORRELATION_ID_HEADER, "req-1")
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("VALIDATION_FAILED")
                .jsonPath("$.errors[0].field")
                .isEqualTo("question")
                .jsonPath("$.correlationId")
                .isEqualTo("req-1")
                .jsonPath("$.instance")
                .isEqualTo(STREAM);
    }

    @Test
    void aStreamRequestStillGetsItsProblemAsJson() {
        client.post()
                .uri(STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void anUnexpectedFailureHidesItsDetails() {
        when(service.stream(any())).thenThrow(new IllegalStateException("secret internals"));

        client.post()
                .uri(STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"question\":\"hi\"}")
                .exchange()
                .expectStatus()
                .is5xxServerError()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("INTERNAL_ERROR")
                .jsonPath("$.detail")
                .value(
                        detail ->
                                org.assertj.core.api.Assertions.assertThat(detail.toString())
                                        .doesNotContain("secret"));
    }

    @Test
    void anUnreadableBodyIsABadRequest() {
        client.post()
                .uri(STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{not json")
                .exchange()
                .expectStatus()
                .isBadRequest()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("VALIDATION_FAILED");
    }
}
