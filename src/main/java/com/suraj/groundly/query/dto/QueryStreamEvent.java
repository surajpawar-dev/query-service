package com.suraj.groundly.query.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * One event of a streamed answer.
 *
 * @param conversationId on the done event of a saved chat, the chat it was saved to
 * @param messageId on the done event of a saved chat, the saved answer
 * @param savedAt on the done event of an answer given again for a repeat question, when it was
 *     first given
 * @param grounding on the done event of an answer from the documents, how well they back it
 */
public record QueryStreamEvent(
        String type,
        String content,
        List<SourceChunk> sources,
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID conversationId,
        @JsonInclude(JsonInclude.Include.NON_NULL) UUID messageId,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant savedAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Grounding grounding) {

    public static final String TYPE_TOKEN = "token";
    public static final String TYPE_SOURCES = "sources";
    public static final String TYPE_DONE = "done";

    public QueryStreamEvent(String type, String content, List<SourceChunk> sources) {
        this(type, content, sources, null, null, null, null);
    }

    public static QueryStreamEvent token(String token) {
        return new QueryStreamEvent(TYPE_TOKEN, token, null);
    }

    public static QueryStreamEvent sources(List<SourceChunk> sources) {
        return new QueryStreamEvent(TYPE_SOURCES, null, sources);
    }

    public static QueryStreamEvent done() {
        return new QueryStreamEvent(TYPE_DONE, null, null);
    }

    /** The end of an answer from the documents, with how well they back it. */
    public static QueryStreamEvent done(Grounding grounding) {
        return new QueryStreamEvent(TYPE_DONE, null, null, null, null, null, grounding);
    }

    /** The end of an answer that was saved to a chat. */
    public static QueryStreamEvent saved(UUID conversationId, UUID messageId) {
        return new QueryStreamEvent(TYPE_DONE, null, null, conversationId, messageId, null, null);
    }

    /** The end of an answer given again for a repeat question, first given at {@code savedAt}. */
    public static QueryStreamEvent repeated(Instant savedAt, Grounding grounding) {
        return new QueryStreamEvent(TYPE_DONE, null, null, null, null, savedAt, grounding);
    }

    /**
     * This event as the end of an answer saved to a chat, keeping when it was first given and how
     * well the documents back it.
     */
    public QueryStreamEvent savedTo(UUID chat, UUID message) {
        return new QueryStreamEvent(TYPE_DONE, null, null, chat, message, savedAt, grounding);
    }

    /** True when the documents held nothing to answer from. */
    public boolean notInDocuments() {
        return grounding != null && grounding.level() == GroundingLevel.NOT_FOUND;
    }

    public boolean isDone() {
        return TYPE_DONE.equals(type);
    }
}
