package com.suraj.rag.query.client.llm;

import com.suraj.rag.query.dto.QueryHistoryMessage;
import java.util.List;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

public interface LlmClient {

    Flux<String> streamGroundedAnswer(String prompt);

    Flux<String> streamDirectAnswer(String question, List<QueryHistoryMessage> history);

    /**
     * Turns a follow-up question into one that makes sense without the earlier messages, such as
     * "and the deposit?" into "What is the deposit for the lease?".
     */
    Mono<String> rewriteQuestion(String question, List<QueryHistoryMessage> history);
}
