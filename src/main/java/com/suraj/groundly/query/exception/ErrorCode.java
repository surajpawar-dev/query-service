package com.suraj.groundly.query.exception;

import com.suraj.groundly.query.platform.error.ApiErrorCode;
import org.springframework.http.HttpStatus;

/** Errors the query service returns, with their status and a short title. */
public enum ErrorCode implements ApiErrorCode {
    QUESTION_TOO_LONG(HttpStatus.BAD_REQUEST, "The question is too long"),
    NO_CONTEXT_FOUND(HttpStatus.NOT_FOUND, "No relevant context was found for the question"),
    EMBEDDING_SEARCH_FAILED(HttpStatus.BAD_GATEWAY, "Searching the documents failed"),
    RERANK_FAILED(HttpStatus.BAD_GATEWAY, "Ranking the search results failed"),
    LLM_STREAM_FAILED(HttpStatus.BAD_GATEWAY, "The language model did not answer"),
    CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Chat not found"),
    ANSWER_NOT_FOUND(HttpStatus.NOT_FOUND, "Answer not found"),
    NOT_AN_ANSWER(HttpStatus.BAD_REQUEST, "Only answers can be rated"),
    QUESTION_LIMIT_REACHED(HttpStatus.TOO_MANY_REQUESTS, "Daily question limit reached");

    private final HttpStatus status;
    private final String title;

    ErrorCode(HttpStatus status, String title) {
        this.status = status;
        this.title = title;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String title() {
        return title;
    }
}
