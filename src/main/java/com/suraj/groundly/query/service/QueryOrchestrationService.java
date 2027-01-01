package com.suraj.groundly.query.service;

import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.client.llm.LlmClient;
import com.suraj.groundly.query.client.rerank.Reranker;
import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.grounding.GroundingScorer;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@Service
public class QueryOrchestrationService {

    private static final String QUESTION_TOO_LONG = "The question can have at most %d characters";

    /** The answer given when nothing in the documents matches, in place of a guess. */
    public static final String NOT_IN_DOCUMENTS =
            "I couldn't find this in your documents, so I won't guess. Try other words, pick more"
                    + " documents, or upload the file that covers it.";

    private final EmbeddingSearchClient embeddingSearchClient;
    private final LlmClient llmClient;
    private final PromptBuilder promptBuilder;
    private final EmbeddingServiceProperties embeddingServiceProperties;
    private final QueryProperties queryProperties;
    private final RetrievalProperties retrievalProperties;
    private final Reranker reranker;
    private final QuestionRewriter questionRewriter;
    private final GroundingScorer groundingScorer;

    public QueryOrchestrationService(
            EmbeddingSearchClient embeddingSearchClient,
            LlmClient llmClient,
            PromptBuilder promptBuilder,
            EmbeddingServiceProperties embeddingServiceProperties,
            QueryProperties queryProperties,
            RetrievalProperties retrievalProperties,
            Reranker reranker,
            QuestionRewriter questionRewriter,
            GroundingScorer groundingScorer) {
        this.embeddingSearchClient = embeddingSearchClient;
        this.llmClient = llmClient;
        this.promptBuilder = promptBuilder;
        this.embeddingServiceProperties = embeddingServiceProperties;
        this.queryProperties = queryProperties;
        this.retrievalProperties = retrievalProperties;
        this.reranker = reranker;
        this.questionRewriter = questionRewriter;
        this.groundingScorer = groundingScorer;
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
                .flatMapMany(
                        searchQuery ->
                                search(request, searchQuery, topK)
                                        .flatMapMany(
                                                found ->
                                                        groundingScorer.matches(
                                                                        searchQuery.question(),
                                                                        found)
                                                                ? answer(
                                                                        request,
                                                                        found,
                                                                        includeSources)
                                                                : notInDocuments()));
    }

    /**
     * The passages a question would be answered from, with no answer written: empty when the
     * documents hold nothing on it. Used to tell whether an answer would change.
     */
    public Mono<List<SourceChunk>> findSources(QueryRequest request) {
        validateQuestionLength(request);
        int topK =
                request.topK() == null ? embeddingServiceProperties.defaultTopK() : request.topK();
        return questionRewriter
                .searchQuery(request.question(), request.history())
                .flatMap(
                        searchQuery ->
                                search(request, searchQuery, topK)
                                        .map(
                                                found ->
                                                        groundingScorer.matches(
                                                                        searchQuery.question(),
                                                                        found)
                                                                ? found
                                                                : List.<SourceChunk>of()));
    }

    private Flux<QueryStreamEvent> answer(
            QueryRequest request, List<SourceChunk> found, boolean includeSources) {
        return Flux.defer(() -> answerFrom(request, Citations.number(found), includeSources));
    }

    private Flux<QueryStreamEvent> answerFrom(
            QueryRequest request, List<SourceChunk> sources, boolean includeSources) {
        String prompt = promptBuilder.build(request, sources);
        StringBuilder answer = new StringBuilder();
        Flux<QueryStreamEvent> answerEvents =
                llmClient
                        .streamGroundedAnswer(prompt)
                        .doOnNext(answer::append)
                        .map(QueryStreamEvent::token);
        Flux<QueryStreamEvent> sourceEvents =
                includeSources ? Flux.just(QueryStreamEvent.sources(sources)) : Flux.empty();
        return answerEvents
                .concatWith(sourceEvents)
                .concatWith(
                        Mono.fromSupplier(
                                () ->
                                        QueryStreamEvent.done(
                                                groundingScorer.score(
                                                        answer.toString(), sources))));
    }

    /** An honest answer, in place of a guess, when the documents hold nothing on the question. */
    private static Flux<QueryStreamEvent> notInDocuments() {
        return Flux.just(
                QueryStreamEvent.token(NOT_IN_DOCUMENTS),
                QueryStreamEvent.done(Grounding.notFound()));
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
