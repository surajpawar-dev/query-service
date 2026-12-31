package com.suraj.rag.query.conversation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.rag.query.dto.QueryRequest;
import com.suraj.rag.query.dto.QueryStreamEvent;
import com.suraj.rag.query.service.QueryOrchestrationService;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class ConversationalQueryServiceTest {

    private final QueryOrchestrationService orchestration = mock(QueryOrchestrationService.class);
    private final ConversationService conversations = mock(ConversationService.class);
    private final ConversationalQueryService service =
            new ConversationalQueryService(orchestration, conversations);

    @Test
    void aQuestionOutsideAChatIsAnsweredAsBefore() {
        QueryRequest request = new QueryRequest("Why?", null, null, null, null, null);
        when(orchestration.stream(request))
                .thenReturn(Flux.just(QueryStreamEvent.token("Because."), QueryStreamEvent.done()));

        StepVerifier.create(service.stream(request))
                .expectNext(QueryStreamEvent.token("Because."))
                .expectNext(QueryStreamEvent.done())
                .verifyComplete();
        verifyNoInteractions(conversations);
    }

    @Test
    void aFailedAnswerIsNotSaved() {
        UUID chat = UUID.randomUUID();
        QueryRequest request = new QueryRequest("Why?", null, null, null, null, null, chat);
        when(conversations.recordQuestion(chat, "Why?")).thenReturn(Mono.just(List.of()));
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.concat(
                                Flux.just(QueryStreamEvent.token("Be")),
                                Flux.error(new IllegalStateException("model stopped"))));

        StepVerifier.create(service.stream(request))
                .expectNext(QueryStreamEvent.token("Be"))
                .verifyError(IllegalStateException.class);
        verify(conversations, never()).recordAnswer(any(), anyString(), anyList());
    }

    @Test
    void aChatThatCannotBeFoundStopsBeforeAnswering() {
        UUID chat = UUID.randomUUID();
        QueryRequest request = new QueryRequest("Why?", null, null, null, null, null, chat);
        when(conversations.recordQuestion(chat, "Why?"))
                .thenReturn(Mono.error(new ConversationNotFoundException(chat)));

        StepVerifier.create(service.stream(request))
                .verifyError(ConversationNotFoundException.class);
        verifyNoInteractions(orchestration);
    }
}
