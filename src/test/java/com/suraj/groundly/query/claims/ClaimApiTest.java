package com.suraj.groundly.query.claims;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.dto.EmbeddingSearchResponse;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.support.PostgresSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class ClaimApiTest extends PostgresSupport {

    private static final String CHECK = "/api/v1/claims/check";
    private static final SourceChunk POLICY =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    0,
                    "Employees may work remotely up to three days a week.",
                    0.9,
                    Map.of("source", "private/asha/remote-work.pdf", "pageNumber", 4));

    @Autowired private WebTestClient client;
    @MockitoBean private EmbeddingSearchClient search;

    @Test
    void aSignedInPersonGetsAVerdictForEachSentence() {
        when(search.search(any()))
                .thenReturn(Mono.just(new EmbeddingSearchResponse(List.of(POLICY), "hybrid")));

        JsonNode body =
                client.mutateWith(mockJwt().jwt(jwt -> jwt.subject("asha-" + UUID.randomUUID())))
                        .post()
                        .uri(CHECK)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(
                                Map.of(
                                        "text",
                                        "Employees may work remotely five days a week. Remote"
                                                + " work is allowed up to three days a week."))
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody(JsonNode.class)
                        .returnResult()
                        .getResponseBody();

        assertThat(body.path("contradicted").asInt()).isEqualTo(1);
        assertThat(body.path("supported").asInt()).isEqualTo(1);
        JsonNode first = body.path("claims").get(0);
        assertThat(first.path("verdict").asText()).isEqualTo("CONTRADICTED");
        assertThat(first.path("reason").asText()).isEqualTo("The document says 3, not 5.");
        assertThat(first.path("source").path("fileName").asText()).isEqualTo("remote-work.pdf");
        assertThat(first.path("source").path("page").asInt()).isEqualTo(4);
    }

    @Test
    void checkingNeedsSignIn() {
        client.post()
                .uri(CHECK)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("text", "Remote work needs approval."))
                .exchange()
                .expectStatus()
                .isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void emptyTextIsABadRequest() {
        client.mutateWith(mockJwt())
                .post()
                .uri(CHECK)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("text", " "))
                .exchange()
                .expectStatus()
                .isBadRequest();
    }
}
