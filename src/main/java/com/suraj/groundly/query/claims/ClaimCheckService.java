package com.suraj.groundly.query.claims;

import com.suraj.groundly.query.client.embedding.EmbeddingSearchClient;
import com.suraj.groundly.query.config.RetrievalProperties;
import com.suraj.groundly.query.dto.EmbeddingSearchRequest;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.grounding.TextMatch;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Checks each sentence of a pasted text against the documents: one search per sentence, then a
 * verdict from {@link ClaimChecker}. Searches run a few at a time and the answer keeps the
 * sentences in their order.
 */
@Slf4j
@Service
public class ClaimCheckService {

    /** The most sentences one check takes. */
    static final int MAX_SENTENCES = 30;

    /** Passages fetched for each sentence. */
    static final int PASSAGES_PER_CLAIM = 4;

    /** Searches that run at the same time. */
    static final int CONCURRENT_SEARCHES = 4;

    private final EmbeddingSearchClient embeddingSearchClient;
    private final RetrievalProperties retrievalProperties;
    private final ClaimChecker checker;

    public ClaimCheckService(
            EmbeddingSearchClient embeddingSearchClient,
            RetrievalProperties retrievalProperties,
            ClaimChecker checker) {
        this.embeddingSearchClient = embeddingSearchClient;
        this.retrievalProperties = retrievalProperties;
        this.checker = checker;
    }

    public Mono<ClaimCheckResponse> check(ClaimCheckRequest request) {
        List<String> sentences = TextMatch.sentences(request.text());
        if (sentences.isEmpty()) {
            return Mono.error(new QueryException(ErrorCode.NOTHING_TO_CHECK));
        }
        if (sentences.size() > MAX_SENTENCES) {
            return Mono.error(
                    new QueryException(
                            ErrorCode.TOO_MANY_CLAIMS,
                            "Check up to %d sentences at a time; this text has %d."
                                    .formatted(MAX_SENTENCES, sentences.size())));
        }
        return Flux.range(0, sentences.size())
                .flatMapSequential(
                        index -> verdict(index, sentences.get(index), request.documentIds()),
                        CONCURRENT_SEARCHES)
                .collectList()
                .map(ClaimCheckResponse::of)
                .doOnNext(
                        response ->
                                log.info(
                                        "Checked {} sentences: {} supported, {} contradicted, {} not found",
                                        response.claims().size(),
                                        response.supported(),
                                        response.contradicted(),
                                        response.notFound()));
    }

    private Mono<ClaimResult> verdict(int index, String sentence, List<UUID> documents) {
        if (TextMatch.terms(sentence).size() < ClaimChecker.MIN_TERMS) {
            return Mono.fromSupplier(() -> checker.check(index, sentence, List.of()));
        }
        return search(sentence, documents).map(found -> checker.check(index, sentence, found));
    }

    private Mono<List<SourceChunk>> search(String sentence, List<UUID> documents) {
        return embeddingSearchClient
                .search(
                        new EmbeddingSearchRequest(
                                sentence,
                                PASSAGES_PER_CLAIM,
                                documents,
                                retrievalProperties.searchMode().toLowerCase(Locale.ROOT),
                                sentence))
                .map(response -> response.matches() == null ? List.of() : response.matches());
    }
}
