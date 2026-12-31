package com.suraj.rag.query.conversation;

import com.suraj.rag.query.dto.QueryRequest;
import com.suraj.rag.query.dto.QueryStreamEvent;
import com.suraj.rag.query.dto.SourceChunk;
import com.suraj.rag.query.service.QueryOrchestrationService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Answers a question, and when it belongs to a saved chat, sends the chat's earlier messages with
 * it and saves the question and the finished answer. The done event then names the saved answer. A
 * failed answer is not saved; the question stays, so the chat shows what was asked.
 */
@Service
public class ConversationalQueryService {

    private final QueryOrchestrationService orchestration;
    private final ConversationService conversations;

    public ConversationalQueryService(
            QueryOrchestrationService orchestration, ConversationService conversations) {
        this.orchestration = orchestration;
        this.conversations = conversations;
    }

    public Flux<QueryStreamEvent> stream(QueryRequest request) {
        UUID conversationId = request.conversationId();
        if (conversationId == null) {
            return orchestration.stream(request);
        }
        return conversations
                .recordQuestion(conversationId, request.question())
                .flatMapMany(
                        history ->
                                Flux.defer(
                                        () ->
                                                recorded(
                                                        conversationId,
                                                        orchestration.stream(
                                                                request.withHistory(history)))));
    }

    private Flux<QueryStreamEvent> recorded(UUID conversationId, Flux<QueryStreamEvent> events) {
        StringBuilder answer = new StringBuilder();
        List<SourceChunk> sources = new ArrayList<>();
        return events.concatMap(
                event -> {
                    if (QueryStreamEvent.TYPE_TOKEN.equals(event.type())
                            && event.content() != null) {
                        answer.append(event.content());
                    } else if (QueryStreamEvent.TYPE_SOURCES.equals(event.type())
                            && event.sources() != null) {
                        sources.addAll(event.sources());
                    }
                    if (!event.isDone()) {
                        return Mono.just(event);
                    }
                    return conversations
                            .recordAnswer(conversationId, answer.toString(), sources)
                            .map(messageId -> QueryStreamEvent.saved(conversationId, messageId));
                });
    }
}
