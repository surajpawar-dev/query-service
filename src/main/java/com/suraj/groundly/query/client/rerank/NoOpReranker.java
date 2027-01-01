package com.suraj.groundly.query.client.rerank;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;

/** Keeps the search order. Used when reranking is switched off. */
@Component
@ConditionalOnProperty(
        prefix = "app.retrieval.reranker",
        name = "provider",
        havingValue = "none",
        matchIfMissing = true)
public class NoOpReranker implements Reranker {

    @Override
    public Mono<List<SourceChunk>> rerank(String question, List<SourceChunk> candidates, int topK) {
        return Mono.just(candidates.size() > topK ? candidates.subList(0, topK) : candidates);
    }
}
