package com.suraj.groundly.query.exception;

import com.suraj.groundly.query.platform.error.ApiErrorCode;
import org.springframework.http.HttpStatus;

/** Errors the query service returns, with their status and a short title. */
public enum ErrorCode implements ApiErrorCode {
    QUESTION_TOO_LONG(HttpStatus.BAD_REQUEST, "The question is too long"),
    EMBEDDING_SEARCH_FAILED(HttpStatus.BAD_GATEWAY, "Searching the documents failed"),
    RERANK_FAILED(HttpStatus.BAD_GATEWAY, "Ranking the search results failed"),
    LLM_STREAM_FAILED(HttpStatus.BAD_GATEWAY, "The language model did not answer"),
    CONVERSATION_NOT_FOUND(HttpStatus.NOT_FOUND, "Chat not found"),
    ANSWER_NOT_FOUND(HttpStatus.NOT_FOUND, "Answer not found"),
    NOT_AN_ANSWER(HttpStatus.BAD_REQUEST, "Only answers can be rated"),
    QUESTION_LIMIT_REACHED(HttpStatus.TOO_MANY_REQUESTS, "Daily question limit reached"),
    SHARE_NOT_FOUND(HttpStatus.NOT_FOUND, "This shared chat does not exist or was removed"),
    SHARE_SIGN_IN_REQUIRED(HttpStatus.UNAUTHORIZED, "Sign in to see this shared chat"),
    NOTHING_TO_SHARE(HttpStatus.BAD_REQUEST, "The chat has no messages to share"),
    TRANSCRIPTION_DISABLED(HttpStatus.NOT_FOUND, "Speech to text is not turned on"),
    AUDIO_TYPE_NOT_SUPPORTED(
            HttpStatus.UNSUPPORTED_MEDIA_TYPE, "This kind of recording is not supported"),
    AUDIO_TOO_LARGE(HttpStatus.PAYLOAD_TOO_LARGE, "The recording is too long"),
    AUDIO_EMPTY(HttpStatus.BAD_REQUEST, "The recording is empty"),
    TRANSCRIPTION_FAILED(HttpStatus.BAD_GATEWAY, "The recording could not be turned into text"),
    NOTHING_TO_CHECK(HttpStatus.BAD_REQUEST, "There is nothing to check"),
    TOO_MANY_CLAIMS(HttpStatus.BAD_REQUEST, "The text has too many sentences to check at once"),
    WATCH_NOT_FOUND(HttpStatus.NOT_FOUND, "Watched question not found"),
    WATCH_LIMIT_REACHED(HttpStatus.CONFLICT, "You are watching as many questions as you can"),
    SLACK_SIGNATURE_INVALID(HttpStatus.UNAUTHORIZED, "The request is not signed by Slack"),
    SLACK_REQUEST_INVALID(HttpStatus.BAD_REQUEST, "The Slack request could not be read"),
    SIGN_IN_REQUIRED(HttpStatus.FORBIDDEN, "Sign in as yourself to manage your data");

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
