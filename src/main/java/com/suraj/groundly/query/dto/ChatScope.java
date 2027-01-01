package com.suraj.groundly.query.dto;

import java.util.List;
import java.util.UUID;

/**
 * Where a saved chat last looked for its answers, so reopening it asks the same place again.
 *
 * @param mode the kind of search
 * @param documentIds the documents searched, for a chosen set or a collection
 * @param collectionId the collection searched, when the question named one
 */
public record ChatScope(QueryMode mode, List<UUID> documentIds, UUID collectionId) {

    public ChatScope {
        documentIds = documentIds == null ? List.of() : List.copyOf(documentIds);
    }

    /** The scope a question was asked in, or {@code null} when it names no mode. */
    public static ChatScope of(QueryRequest request) {
        if (request.mode() == null) {
            return null;
        }
        return new ChatScope(request.mode(), request.documentIds(), request.collectionId());
    }
}
