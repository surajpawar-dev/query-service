package com.suraj.rag.query.service;

import com.suraj.rag.query.client.embedding.EmbeddingSearchClient;
import com.suraj.rag.query.client.llm.LlmClient;
import com.suraj.rag.query.client.rerank.Reranker;
import com.suraj.rag.query.config.EmbeddingServiceProperties;
import com.suraj.rag.query.config.QueryProperties;
import com.suraj.rag.query.config.RetrievalProperties;
import com.suraj.rag.query.dto.EmbeddingSearchRequest;
import com.suraj.rag.query.dto.QueryMode;
import com.suraj.rag.query.dto.QueryRequest;
import com.suraj.rag.query.dto.QueryStreamEvent;
import com.suraj.rag.query.exception.ErrorCode;
import com.suraj.rag.query.exception.QueryException;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
public class QueryOrchestrationService {

    private static final String QUESTION_TOO_LONG = "The question can have at most %d characters";
    private static final String USER_ROLE = "user";
    private static final String ROLE_SEPARATOR = ": ";
    private static final String LINE_BREAK = "\n";

    private final EmbeddingSearchClient embeddingSearchClient;
    private final LlmClient llmClient;
    private final PromptBuilder promptBuilder;
    private final EmbeddingServiceProperties embeddingServiceProperties;
    private final QueryProperties queryProperties;
    private final RetrievalProperties retrievalProperties;
    private final Reranker reranker;

    public QueryOrchestrationService(
            EmbeddingSearchClient embeddingSearchClient,
            LlmClient llmClient,
            PromptBuilder promptBuilder,
            EmbeddingServiceProperties embeddingServiceProperties,
            QueryProperties queryProperties,
            RetrievalProperties retrievalProperties,
            Reranker reranker) {
        this.embeddingSearchClient = embeddingSearchClient;
        this.llmClient = llmClient;
        this.promptBuilder = promptBuilder;
        this.embeddingServiceProperties = embeddingServiceProperties;
        this.queryProperties = queryProperties;
        this.retrievalProperties = retrievalProperties;
        this.reranker = reranker;
    }

    public Flux<QueryStreamEvent> stream(QueryRequest request) {
        validateQuestionLength(request);
        if (request.mode() == QueryMode.GENERAL) {
            return llmClient
                    .streamDirectAnswer(request.question(), request.history())
                    .map(QueryStreamEvent::token)
                    .concatWithValues(QueryStreamEvent.done());
        }

        int topK =
                request.topK() == null ? embeddingServiceProperties.defaultTopK() : request.topK();
        boolean includeSources =
                request.includeSources() == null
                        ? queryProperties.includeSourcesByDefault()
                        : request.includeSources();

        return embeddingSearchClient
                .search(
                        new EmbeddingSearchRequest(
                                buildSearchQuery(request),
                                candidateCount(topK),
                                request.documentIds(),
                                retrievalProperties.searchMode().toLowerCase(Locale.ROOT),
                                request.question()))
                .flatMap(
                        response ->
                                reranker.rerank(
                                        request.question(),
                                        response.matches() == null ? List.of() : response.matches(),
                                        topK))
                .flatMapMany(
                        sources -> {
                            if (sources.isEmpty()) {
                                return Flux.error(new QueryException(ErrorCode.NO_CONTEXT_FOUND));
                            }
                            String prompt = promptBuilder.build(request, sources);
                            Flux<QueryStreamEvent> answerEvents =
                                    llmClient
                                            .streamGroundedAnswer(prompt)
                                            .map(QueryStreamEvent::token);
                            Flux<QueryStreamEvent> sourceEvents =
                                    includeSources
                                            ? Flux.just(QueryStreamEvent.sources(sources))
                                            : Flux.empty();
                            return answerEvents
                                    .concatWith(sourceEvents)
                                    .concatWithValues(QueryStreamEvent.done());
                        });
    }

    /** Fetches extra chunks when a reranker will pick the best {@code topK} of them. */
    private int candidateCount(int topK) {
        RetrievalProperties.Reranker rerank = retrievalProperties.reranker();
        if (!rerank.enabled()) {
            return topK;
        }
        return Math.max(
                topK, Math.min(rerank.maxCandidates(), topK * rerank.candidateMultiplier()));
    }

    private void validateQuestionLength(QueryRequest request) {
        if (request.question() != null
                && request.question().length() > queryProperties.maxQuestionLength()) {
            throw new QueryException(
                    ErrorCode.QUESTION_TOO_LONG,
                    QUESTION_TOO_LONG.formatted(queryProperties.maxQuestionLength()));
        }
    }

    private String buildSearchQuery(QueryRequest request) {
        if (request.history() == null || request.history().isEmpty()) {
            return request.question();
        }
        StringBuilder query = new StringBuilder();
        request.history().stream()
                .filter(message -> message.content() != null && !message.content().isBlank())
                .forEach(
                        message ->
                                query.append(message.role())
                                        .append(ROLE_SEPARATOR)
                                        .append(message.content())
                                        .append(LINE_BREAK));
        query.append(USER_ROLE).append(ROLE_SEPARATOR).append(request.question());
        return query.toString();
    }
}
