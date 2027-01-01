package com.suraj.groundly.query.service;

import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.client.llm.LlmClient;
import com.suraj.groundly.query.client.rerank.Reranker;
import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class QueryOrchestrationService {

    private static final String QUESTION_TOO_LONG = "The question can have at most %d characters";

    private final EmbeddingSearchClient embeddingSearchClient;
    private final LlmClient llmClient;
    private final PromptBuilder promptBuilder;
    private final EmbeddingServiceProperties embeddingServiceProperties;
    private final QueryProperties queryProperties;
    private final RetrievalProperties retrievalProperties;
    private final Reranker reranker;
    private final QuestionRewriter questionRewriter;

    public QueryOrchestrationService(
            EmbeddingSearchClient embeddingSearchClient,
            LlmClient llmClient,
            PromptBuilder promptBuilder,
            EmbeddingServiceProperties embeddingServiceProperties,
            QueryProperties queryProperties,
            RetrievalProperties retrievalProperties,
            Reranker reranker,
            QuestionRewriter questionRewriter) {
        this.embeddingSearchClient = embeddingSearchClient;
        this.llmClient = llmClient;
        this.promptBuilder = promptBuilder;
        this.embeddingServiceProperties = embeddingServiceProperties;
        this.queryProperties = queryProperties;
        this.retrievalProperties = retrievalProperties;
        this.reranker = reranker;
        this.questionRewriter = questionRewriter;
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

        return questionRewriter
                .searchQuery(request.question(), request.history())
                .flatMap(searchQuery -> search(request, searchQuery, topK))
                .flatMapMany(
                        found -> {
                            if (found.isEmpty()) {
                                return Flux.error(new QueryException(ErrorCode.NO_CONTEXT_FOUND));
                            }
                            List<SourceChunk> sources = Citations.number(found);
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

    private Mono<List<SourceChunk>> search(QueryRequest request, SearchQuery query, int topK) {
        return embeddingSearchClient
                .search(
                        new EmbeddingSearchRequest(
                                query.text(),
                                candidateCount(topK),
                                request.documentIds(),
                                retrievalProperties.searchMode().toLowerCase(Locale.ROOT),
                                query.question()))
                .flatMap(
                        response ->
                                reranker.rerank(
                                        query.question(),
                                        response.matches() == null ? List.of() : response.matches(),
                                        topK));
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
}
