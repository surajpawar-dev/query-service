package com.suraj.groundly.query.dto;

import java.util.List;
import java.util.UUID;

/**
 * @param query text embedded for the vector search (includes recent history)
 * @param topK chunks to return
 * @param documentIds limits the search to these documents when not empty
 * @param mode {@code vector} or {@code hybrid}
 * @param keywordQuery words for the keyword side of a hybrid search (the question alone)
 */
public record EmbeddingSearchRequest(
        String query, Integer topK, List<UUID> documentIds, String mode, String keywordQuery) {}
