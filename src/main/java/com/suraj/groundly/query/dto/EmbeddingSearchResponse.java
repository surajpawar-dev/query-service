package com.suraj.groundly.query.dto;

import java.util.List;

/**
 * @param matches best chunks first
 * @param mode the search mode the embedding service used; empty from older versions
 */
public record EmbeddingSearchResponse(List<SourceChunk> matches, String mode) {}
