package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.dto.ChatScope;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.savedanswer.SavedAnswerService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * Answers a question, and when it belongs to a saved chat, sends the chat's earlier messages with
 * it and saves the question and the finished answer. The done event then names the saved answer. A
 * failed answer is not saved; the question stays, so the chat shows what was asked. A repeat of a
 * question answered a moment ago gets the same answer, as {@link SavedAnswerService} decides.
 */
@Service
public class ConversationalQueryService {

    private final SavedAnswerService answers;
    private final ConversationService conversations;

    public ConversationalQueryService(
            SavedAnswerService answers, ConversationService conversations) {
        this.answers = answers;
        this.conversations = conversations;
    }

    public Flux<QueryStreamEvent> stream(QueryRequest request) {
        UUID conversationId = request.conversationId();
        if (conversationId == null) {
            return answers.stream(request);
        }
        return conversations
                .recordQuestion(conversationId, request.question(), ChatScope.of(request))
                .flatMapMany(
                        history ->
                                Flux.defer(
                                        () ->
                                                recorded(
                                                        conversationId,
                                                        answers.stream(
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
                            .recordAnswer(
                                    conversationId, answer.toString(), sources, event.grounding())
                            .map(messageId -> event.savedTo(conversationId, messageId));
                });
    }
}
