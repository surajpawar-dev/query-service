package com.suraj.groundly.query.claims;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.UUID;

/**
 * The passage a verdict rests on.
 *
 * @param quote the sentence of the passage closest to the claim
 * @param passage the whole passage, so the reader can see the quote in context
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ClaimSource(
        UUID documentId,
        UUID chunkId,
        Integer chunkOrder,
        String fileName,
        Object page,
        String quote,
        String passage) {}
