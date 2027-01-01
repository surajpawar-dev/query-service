package com.suraj.groundly.query.client.embedding;

import com.suraj.groundly.query.common.ResilienceNames;
import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.EmbeddingSearchResponse;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.platform.resilience.ReactiveResilience;
import java.time.Duration;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

@Component
public class EmbeddingSearchClient {

    private static final String SEARCH = "/api/v1/embeddings/search";

    private final WebClient webClient;
    private final Duration requestTimeout;
    private final ReactiveResilience resilience;

    public EmbeddingSearchClient(
            WebClient.Builder webClientBuilder,
            EmbeddingServiceProperties properties,
            ReactiveResilience resilience) {
        this.resilience = resilience;
        this.webClient =
                webClientBuilder
                        .clone()
                        .baseUrl(properties.baseUrl())
                        .filter(BearerTokenForwarding.filter())
                        .build();
        this.requestTimeout = properties.requestTimeout();
    }

    public Mono<EmbeddingSearchResponse> search(EmbeddingSearchRequest request) {
        Mono<EmbeddingSearchResponse> call =
                webClient
                        .post()
                        .uri(SEARCH)
                        .bodyValue(request)
                        .retrieve()
                        .bodyToMono(EmbeddingSearchResponse.class)
                        .timeout(requestTimeout);
        return resilience
                .mono(ResilienceNames.EMBEDDING_SEARCH, call)
                .onErrorMap(
                        exception -> !(exception instanceof ApplicationException),
                        exception ->
                                new QueryException(ErrorCode.EMBEDDING_SEARCH_FAILED, exception));
    }
}
