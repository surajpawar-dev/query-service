package com.suraj.groundly.query.client.rerank;

import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import reactor.core.publisher.Mono;

/** Reorders found chunks by how well each one answers the question. */
public interface Reranker {

    /**
     * @param question the user's question
     * @param candidates chunks in search order
     * @param topK how many chunks to keep
     * @return at most {@code topK} chunks, best first
     */
    Mono<List<SourceChunk>> rerank(String question, List<SourceChunk> candidates, int topK);
}
