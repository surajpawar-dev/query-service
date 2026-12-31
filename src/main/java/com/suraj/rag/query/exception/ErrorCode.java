package com.suraj.rag.query.exception;

public enum ErrorCode {
    VALIDATION_ERROR,
    EMBEDDING_SEARCH_FAILED,
    RERANK_FAILED,
    LLM_STREAM_FAILED,
    NO_CONTEXT_FOUND,
    INTERNAL_ERROR
}
