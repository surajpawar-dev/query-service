package com.suraj.groundly.query.common;

/** Names of the circuit breakers and retries, matching {@code resilience4j.*.instances}. */
public final class ResilienceNames {

    public static final String EMBEDDING_SEARCH = "embedding-search";
    public static final String RERANKER = "reranker";
    public static final String LLM = "llm";
    public static final String TRANSCRIPTION = "transcription";

    private ResilienceNames() {}
}
