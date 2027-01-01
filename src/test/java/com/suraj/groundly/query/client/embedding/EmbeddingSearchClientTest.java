package com.suraj.groundly.query.client.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.support.StubServer;
import com.suraj.groundly.query.support.TestResilience;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;

class EmbeddingSearchClientTest {

    private static final String SEARCH = "/api/v1/embeddings/search";
    private static final String EMPTY_RESULT = "{\"matches\":[],\"mode\":\"HYBRID\"}";

    private StubServer embedding;
    private EmbeddingSearchClient client;
    private final EmbeddingSearchRequest request =
            new EmbeddingSearchRequest("refund policy", 3, List.of(), "hybrid", "refund policy");

    @BeforeEach
    void setUp() {
        embedding = new StubServer();
        client =
                new EmbeddingSearchClient(
                        WebClient.builder(),
                        new EmbeddingServiceProperties(embedding.url(), 5, Duration.ofSeconds(5)),
                        TestResilience.withRetries(3));
    }

    @AfterEach
    void tearDown() {
        embedding.close();
    }

    @Test
    void returnsTheMatches() {
        embedding.reply(SEARCH, 200, "application/json", EMPTY_RESULT);

        StepVerifier.create(client.search(request))
                .assertNext(response -> assertThat(response.mode()).isEqualTo("HYBRID"))
                .verifyComplete();
    }

    @Test
    void retriesAServerErrorAndThenSucceeds() {
        AtomicInteger attempts = new AtomicInteger();
        embedding.handle(
                SEARCH,
                call ->
                        attempts.incrementAndGet() < 3
                                ? new StubServer.Reply(503, "application/json", "{}")
                                : StubServer.Reply.json(EMPTY_RESULT));

        StepVerifier.create(client.search(request))
                .assertNext(response -> assertThat(response.matches()).isEmpty())
                .verifyComplete();
        assertThat(attempts).hasValue(3);
    }

    @Test
    void aServerThatKeepsFailingBecomesABadGateway() {
        embedding.reply(SEARCH, 500, "application/json", "{}");

        StepVerifier.create(client.search(request))
                .expectErrorSatisfies(
                        error ->
                                assertThat(error)
                                        .isInstanceOfSatisfying(
                                                QueryException.class,
                                                failure ->
                                                        assertThat(failure.errorCode())
                                                                .isEqualTo(
                                                                        ErrorCode
                                                                                .EMBEDDING_SEARCH_FAILED)))
                .verify();
        assertThat(embedding.calls()).hasSize(3);
    }

    @Test
    void aRejectedRequestIsNotRetried() {
        embedding.reply(SEARCH, 403, "application/json", "{}");

        StepVerifier.create(client.search(request)).expectError(QueryException.class).verify();
        assertThat(embedding.calls()).hasSize(1);
    }
}
