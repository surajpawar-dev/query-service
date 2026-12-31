package com.suraj.rag.query.client.rerank;

import com.suraj.rag.query.config.RetrievalProperties;
import com.suraj.rag.query.dto.SourceChunk;
import com.suraj.rag.query.exception.ErrorCode;
import com.suraj.rag.query.exception.QueryException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Reranks with a cross-encoder served by Hugging Face Text Embeddings Inference (TEI), for example
 * {@code BAAI/bge-reranker-base}. A cross-encoder reads the question and each chunk together, so it
 * judges relevance better than comparing two separate embeddings.
 */
@Component
@ConditionalOnProperty(prefix = "app.retrieval.reranker", name = "provider", havingValue = "tei")
public class TeiReranker implements Reranker {

    static final String RETRIEVAL_SCORE_KEY = "retrievalScore";
    private static final Logger log = LoggerFactory.getLogger(TeiReranker.class);
    private static final String RERANK_PATH = "/rerank";

    private final WebClient webClient;
    private final RetrievalProperties.Reranker properties;

    public TeiReranker(
            WebClient.Builder webClientBuilder, RetrievalProperties retrievalProperties) {
        this.properties = retrievalProperties.reranker();
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new IllegalStateException(
                    "app.retrieval.reranker.base-url (RERANKER_BASE_URL) is required for the tei"
                            + " reranker");
        }
        this.webClient = webClientBuilder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public Mono<List<SourceChunk>> rerank(String question, List<SourceChunk> candidates, int topK) {
        if (candidates.size() <= 1) {
            return Mono.just(candidates);
        }
        List<String> texts =
                candidates.stream()
                        .map(chunk -> chunk.content() == null ? "" : chunk.content())
                        .toList();
        return webClient
                .post()
                .uri(RERANK_PATH)
                .bodyValue(Map.of("query", question, "texts", texts, "truncate", true))
                .retrieve()
                .bodyToFlux(RerankScore.class)
                .collectList()
                .timeout(properties.requestTimeout())
                .map(scores -> reorder(candidates, scores, topK))
                .onErrorResume(
                        exception -> {
                            if (properties.failOpen()) {
                                log.warn(
                                        "Reranker failed, keeping the search order: {}",
                                        exception.getMessage());
                                return Mono.just(
                                        candidates.size() > topK
                                                ? candidates.subList(0, topK)
                                                : candidates);
                            }
                            return Mono.error(
                                    new QueryException(
                                            ErrorCode.RERANK_FAILED,
                                            HttpStatus.BAD_GATEWAY,
                                            "Reranking failed"));
                        });
    }

    static List<SourceChunk> reorder(
            List<SourceChunk> candidates, List<RerankScore> scores, int topK) {
        List<RerankScore> ranked = new ArrayList<>(scores);
        ranked.removeIf(score -> score.index() < 0 || score.index() >= candidates.size());
        ranked.sort(Comparator.comparingDouble(RerankScore::score).reversed());
        return ranked.stream()
                .limit(topK)
                .map(score -> withScore(candidates.get(score.index()), score.score()))
                .toList();
    }

    private static SourceChunk withScore(SourceChunk chunk, double rerankScore) {
        Map<String, Object> metadata =
                chunk.metadata() == null
                        ? new LinkedHashMap<>()
                        : new LinkedHashMap<>(chunk.metadata());
        metadata.put(RETRIEVAL_SCORE_KEY, chunk.score());
        return new SourceChunk(
                chunk.documentId(),
                chunk.chunkId(),
                chunk.chunkOrder(),
                chunk.content(),
                rerankScore,
                metadata);
    }

    record RerankScore(int index, double score) {}
}
