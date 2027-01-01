package com.suraj.groundly.query.client.rerank;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.support.TestResilience;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;

class TeiRerankerTest {

    private final SourceChunk first = chunk("refund policy", 0.9);
    private final SourceChunk second = chunk("invoice INV-2041", 0.8);
    private final SourceChunk third = chunk("leave policy", 0.7);

    @Test
    void reordersByRerankScoreAndKeepsRetrievalScore() {
        List<SourceChunk> reordered =
                TeiReranker.reorder(
                        List.of(first, second, third),
                        List.of(
                                new TeiReranker.RerankScore(0, 0.10),
                                new TeiReranker.RerankScore(1, 0.95),
                                new TeiReranker.RerankScore(2, 0.40)),
                        2);

        assertThat(reordered)
                .extracting(SourceChunk::chunkId)
                .containsExactly(second.chunkId(), third.chunkId());
        assertThat(reordered.get(0).score()).isEqualTo(0.95);
        assertThat(reordered.get(0).metadata()).containsEntry(TeiReranker.RETRIEVAL_SCORE_KEY, 0.8);
    }

    @Test
    void ignoresScoresForUnknownPositions() {
        List<SourceChunk> reordered =
                TeiReranker.reorder(
                        List.of(first),
                        List.of(
                                new TeiReranker.RerankScore(5, 0.99),
                                new TeiReranker.RerankScore(0, 0.20)),
                        3);

        assertThat(reordered).extracting(SourceChunk::chunkId).containsExactly(first.chunkId());
    }

    @Test
    void keepsSearchOrderWhenRerankerIsDown() {
        TeiReranker reranker = reranker(true);

        StepVerifier.create(reranker.rerank("refund?", List.of(first, second, third), 2))
                .assertNext(
                        chunks ->
                                assertThat(chunks)
                                        .extracting(SourceChunk::chunkId)
                                        .containsExactly(first.chunkId(), second.chunkId()))
                .verifyComplete();
    }

    @Test
    void failsQueryWhenRerankerIsDownAndFailOpenIsOff() {
        TeiReranker reranker = reranker(false);

        StepVerifier.create(reranker.rerank("refund?", List.of(first, second), 1))
                .expectErrorMessage("Ranking the search results failed")
                .verify();
    }

    private TeiReranker reranker(boolean failOpen) {
        // Nothing listens on port 1, so every call fails to connect.
        return new TeiReranker(
                WebClient.builder(),
                new RetrievalProperties(
                        "hybrid",
                        new RetrievalProperties.Reranker(
                                RetrievalProperties.RerankerProvider.TEI,
                                "http://127.0.0.1:1",
                                4,
                                40,
                                Duration.ofSeconds(2),
                                failOpen)),
                TestResilience.noRetries());
    }

    private static SourceChunk chunk(String content, double score) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, content, score, Map.of());
    }
}
