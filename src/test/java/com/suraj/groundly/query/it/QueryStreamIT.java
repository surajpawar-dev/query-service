package com.suraj.groundly.query.it;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.support.PostgresSupport;
import com.suraj.groundly.query.support.StubServer;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Runs a question through the real service over HTTP: search in the embedding service, rerank, then
 * stream the model's answer back as server-sent events. The three downstream services are small
 * local HTTP stubs.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class QueryStreamIT extends PostgresSupport {

    private static final StubServer EMBEDDING = new StubServer();
    private static final StubServer RERANKER = new StubServer();
    private static final StubServer OLLAMA = new StubServer();
    private static final UUID DOCUMENT = UUID.randomUUID();
    private static final String CORRELATION_HEADER = "X-Correlation-Id";
    private static final String CORRELATION_ID = "it-question-1";
    private static final ParameterizedTypeReference<ServerSentEvent<String>> EVENT =
            new ParameterizedTypeReference<>() {};

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("app.embedding-service.base-url", EMBEDDING::url);
        registry.add("app.retrieval.reranker.provider", () -> "tei");
        registry.add("app.retrieval.reranker.base-url", RERANKER::url);
        registry.add("app.llm.base-url", OLLAMA::url);
        registry.add("security.jwt.enabled", () -> "false");
    }

    @Autowired private WebTestClient client;
    private final ObjectMapper mapper = new ObjectMapper();

    @AfterAll
    static void stop() {
        EMBEDDING.close();
        RERANKER.close();
        OLLAMA.close();
    }

    @BeforeEach
    void reset() {
        EMBEDDING.reset();
        RERANKER.reset();
        OLLAMA.reset();
    }

    @Test
    void aDocumentQuestionStreamsRerankedSourcesAndTheAnswer() throws Exception {
        EMBEDDING.reply(
                "/api/v1/embeddings/search",
                200,
                "application/json",
                mapper.writeValueAsString(
                        Map.of(
                                "mode",
                                "HYBRID",
                                "matches",
                                List.of(
                                        match(0, "The cafeteria opens at eight."),
                                        match(1, "Invoice INV-3107 totals INR 247,800.")))));
        RERANKER.reply(
                "/rerank",
                200,
                "application/json",
                "[{\"index\":1,\"score\":0.97},{\"index\":0,\"score\":0.02}]");
        OLLAMA.reply(
                "/api/chat",
                200,
                "application/x-ndjson",
                """
                {"message":{"role":"assistant","content":"It totals"},"done":false}
                {"message":{"role":"assistant","content":" INR 247,800."},"done":false}
                {"message":{"role":"assistant","content":""},"done":true}
                """);

        List<ServerSentEvent<String>> events =
                ask(
                        Map.of(
                                "question",
                                "What does invoice INV-3107 total?",
                                "mode",
                                "SPECIFIC",
                                "documentIds",
                                List.of(DOCUMENT),
                                "topK",
                                1,
                                "includeSources",
                                true));

        assertThat(events).extracting(ServerSentEvent::event).contains("sources", "token", "done");
        JsonNode sources =
                mapper.readTree(
                        events.stream()
                                .filter(event -> "sources".equals(event.event()))
                                .findFirst()
                                .orElseThrow()
                                .data());
        assertThat(sources.toString()).contains("INV-3107").doesNotContain("cafeteria");
        String answer =
                events.stream()
                        .filter(event -> "token".equals(event.event()))
                        .map(event -> readText(event.data()))
                        .reduce("", String::concat);
        assertThat(answer).contains("INR 247,800");

        JsonNode search = mapper.readTree(EMBEDDING.calls().get(0).body());
        assertThat(search.get("documentIds").get(0).asText()).isEqualTo(DOCUMENT.toString());
        assertThat(search.get("topK").asInt()).isGreaterThan(1);
        assertThat(OLLAMA.calls().get(0).body()).contains("INV-3107");
        assertThat(EMBEDDING.calls().get(0).header(CORRELATION_HEADER)).isEqualTo(CORRELATION_ID);
        assertThat(OLLAMA.calls().get(0).header(CORRELATION_HEADER)).isEqualTo(CORRELATION_ID);
    }

    @Test
    void aRepeatQuestionIsAnsweredFromTheSavedAnswerUntilAFreshOneIsAskedFor() throws Exception {
        EMBEDDING.reply(
                "/api/v1/embeddings/search",
                200,
                "application/json",
                mapper.writeValueAsString(
                        Map.of("mode", "HYBRID", "matches", List.of(match(0, "Opens at 8.")))));
        RERANKER.reply("/rerank", 200, "application/json", "[{\"index\":0,\"score\":0.9}]");
        OLLAMA.reply(
                "/api/chat",
                200,
                "application/x-ndjson",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"At 8.\"},\"done\":true}\n");

        List<ServerSentEvent<String>> first =
                ask(Map.of("question", "When does the cafeteria open?", "mode", "ALL_DOCUMENTS"));
        List<ServerSentEvent<String>> repeat =
                ask(Map.of("question", "when does the cafeteria open", "mode", "ALL_DOCUMENTS"));

        assertThat(doneOf(first).has("savedAt")).isFalse();
        assertThat(doneOf(repeat).has("savedAt")).isTrue();
        assertThat(repeat).extracting(ServerSentEvent::event).contains("token", "sources");
        assertThat(OLLAMA.calls()).hasSize(1);
        assertThat(EMBEDDING.calls()).hasSize(1);

        List<ServerSentEvent<String>> fresh =
                ask(
                        Map.of(
                                "question",
                                "When does the cafeteria open?",
                                "mode",
                                "ALL_DOCUMENTS",
                                "fresh",
                                true));

        assertThat(doneOf(fresh).has("savedAt")).isFalse();
        assertThat(OLLAMA.calls()).hasSize(2);
    }

    @Test
    void aGeneralQuestionSkipsTheDocuments() {
        OLLAMA.reply(
                "/api/chat",
                200,
                "application/x-ndjson",
                "{\"message\":{\"role\":\"assistant\",\"content\":\"Hello\"},\"done\":true}\n");

        List<ServerSentEvent<String>> events =
                ask(Map.of("question", "Say hello", "mode", "GENERAL"));

        assertThat(events).extracting(ServerSentEvent::event).contains("token", "done");
        assertThat(EMBEDDING.calls()).isEmpty();
    }

    @Test
    void noMatchingChunksGetAnHonestAnswerInsteadOfAnError() {
        EMBEDDING.reply(
                "/api/v1/embeddings/search",
                200,
                "application/json",
                "{\"mode\":\"HYBRID\",\"matches\":[]}");

        List<ServerSentEvent<String>> events =
                ask(Map.of("question", "Anything?", "mode", "ALL_DOCUMENTS"));

        assertThat(events).extracting(ServerSentEvent::event).containsExactly("token", "done");
        assertThat(events.get(0).data()).contains("couldn't find this in your documents");
        assertThat(events.get(1).data()).contains("\"level\":\"NOT_FOUND\"");
    }

    @Test
    void aDownEmbeddingServiceIsABadGateway() {
        EMBEDDING.reply("/api/v1/embeddings/search", 503, "application/json", "{}");

        client.post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("question", "Anything?", "mode", "ALL_DOCUMENTS"))
                .exchange()
                .expectStatus()
                .isEqualTo(502);
    }

    @Test
    void aBlankQuestionIsRejected() {
        client.post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("question", " "))
                .exchange()
                .expectStatus()
                .isBadRequest();
    }

    private JsonNode doneOf(List<ServerSentEvent<String>> events) throws Exception {
        return mapper.readTree(
                events.stream()
                        .filter(event -> "done".equals(event.event()))
                        .findFirst()
                        .orElseThrow()
                        .data());
    }

    private List<ServerSentEvent<String>> ask(Map<String, Object> request) {
        return client.post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .header(CORRELATION_HEADER, CORRELATION_ID)
                .bodyValue(request)
                .exchange()
                .expectStatus()
                .isOk()
                .returnResult(EVENT)
                .getResponseBody()
                .collectList()
                .block();
    }

    private String readText(String data) {
        try {
            JsonNode node = mapper.readTree(data);
            return node.path("content").asText(node.path("token").asText(""));
        } catch (Exception exception) {
            return data;
        }
    }

    private static Map<String, Object> match(int order, String content) {
        return Map.of(
                "documentId",
                DOCUMENT,
                "chunkId",
                UUID.randomUUID(),
                "chunkOrder",
                order,
                "content",
                content,
                "score",
                0.5,
                "metadata",
                Map.of("fileName", "doc.pdf"));
    }
}
