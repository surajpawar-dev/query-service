package com.suraj.groundly.query.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * How chunks are found and ordered before they go into the prompt.
 *
 * @param searchMode {@code hybrid} (keyword + vector) or {@code vector}, sent to the embedding
 *     service on every search
 * @param reranker optional second pass that reorders the found chunks
 */
@Validated
@ConfigurationProperties(prefix = "app.retrieval")
public record RetrievalProperties(
        @NotBlank @Pattern(regexp = "(?i)vector|hybrid") String searchMode,
        @Valid @NotNull Reranker reranker) {

    /**
     * @param provider {@code none} (keep the search order), {@code local} (rank by the question's
     *     words, with no model server) or {@code tei} (a cross-encoder served with the Text
     *     Embeddings Inference {@code /rerank} API)
     * @param baseUrl reranker address, for {@code tei}
     * @param candidateMultiplier how many more chunks than {@code topK} to fetch for reranking
     * @param maxCandidates upper limit on the chunks sent to the reranker
     * @param requestTimeout how long to wait for the reranker
     * @param failOpen keep the search order when the reranker fails, instead of failing the query
     */
    public record Reranker(
            @NotNull RerankerProvider provider,
            String baseUrl,
            @Min(1) @Max(10) int candidateMultiplier,
            @Min(1) @Max(100) int maxCandidates,
            @NotNull Duration requestTimeout,
            boolean failOpen) {

        public boolean enabled() {
            return provider != RerankerProvider.NONE;
        }
    }

    public enum RerankerProvider {
        NONE,
        LOCAL,
        TEI
    }
}
