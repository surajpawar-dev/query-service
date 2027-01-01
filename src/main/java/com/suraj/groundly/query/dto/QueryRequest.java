package com.suraj.groundly.query.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

/**
 * A question to answer.
 *
 * @param conversationId a saved chat to continue; its earlier messages are used in place of {@code
 *     history}, and the question and answer are saved to it
 * @param fresh true answers afresh even when the same question was answered a moment ago, and keeps
 *     the new answer in place of the old one
 * @param collectionId the collection the documents came from, kept with a saved chat so it reopens
 *     on the same collection
 */
public record QueryRequest(
        @NotBlank @Size(max = 2000) String question,
        QueryMode mode,
        @Min(1) @Max(50) Integer topK,
        List<UUID> documentIds,
        Boolean includeSources,
        @Valid @Size(max = 12) List<QueryHistoryMessage> history,
        UUID conversationId,
        Boolean fresh,
        UUID collectionId) {

    /** A question that may be answered afresh, asked without naming a collection. */
    public QueryRequest(
            String question,
            QueryMode mode,
            Integer topK,
            List<UUID> documentIds,
            Boolean includeSources,
            List<QueryHistoryMessage> history,
            UUID conversationId,
            Boolean fresh) {
        this(
                question,
                mode,
                topK,
                documentIds,
                includeSources,
                history,
                conversationId,
                fresh,
                null);
    }

    /** A question that is not part of a saved chat. */
    public QueryRequest(
            String question,
            QueryMode mode,
            Integer topK,
            List<UUID> documentIds,
            Boolean includeSources,
            List<QueryHistoryMessage> history) {
        this(question, mode, topK, documentIds, includeSources, history, null);
    }

    /**
     * A question that may belong to a saved chat, answered from a saved answer when there is one.
     */
    public QueryRequest(
            String question,
            QueryMode mode,
            Integer topK,
            List<UUID> documentIds,
            Boolean includeSources,
            List<QueryHistoryMessage> history,
            UUID conversationId) {
        this(question, mode, topK, documentIds, includeSources, history, conversationId, null);
    }

    /** Whether the question must be answered afresh. */
    public boolean wantsFreshAnswer() {
        return Boolean.TRUE.equals(fresh);
    }

    /** The same question with other earlier messages. */
    public QueryRequest withHistory(List<QueryHistoryMessage> earlier) {
        return new QueryRequest(
                question,
                mode,
                topK,
                documentIds,
                includeSources,
                earlier,
                conversationId,
                fresh,
                collectionId);
    }
}
