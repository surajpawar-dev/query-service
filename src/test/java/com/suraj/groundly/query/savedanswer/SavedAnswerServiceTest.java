package com.suraj.groundly.query.savedanswer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.SavedAnswerProperties;
import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.grounding.GroundingScorer;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

class SavedAnswerServiceTest {

    private static final String QUESTION = "When is rent due?";
    private static final Instant FIRST = Instant.parse("2026-12-31T09:00:00Z");
    private static final SourceChunk SOURCE =
            new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, "Rent", 0.9, Map.of());
    private static final SavedAnswerKey KEY =
            SavedAnswerKey.of(QUESTION, QueryMode.ALL_DOCUMENTS, 5, true, null);

    private static final GroundingScorer SCORER = new GroundingScorer();

    private final QueryOrchestrationService orchestration = mock(QueryOrchestrationService.class);
    private final SavedAnswerStore store = mock(SavedAnswerStore.class);
    private final CurrentUser currentUser = mock(CurrentUser.class);
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();

    private SavedAnswerService service(boolean enabled) {
        when(currentUser.id()).thenReturn(Mono.just("asha"));
        return new SavedAnswerService(
                orchestration,
                store,
                currentUser,
                Schedulers.immediate(),
                meters,
                new SavedAnswerProperties(enabled, Duration.ofHours(6)),
                new EmbeddingServiceProperties("http://localhost:8082", 5, Duration.ofSeconds(5)),
                new QueryProperties(2000, true),
                SCORER);
    }

    @Test
    void aRepeatQuestionGetsTheSavedAnswerWithNoSearchOrModelCall() {
        when(store.find("asha", KEY)).thenReturn(Optional.of(saved(List.of(SOURCE))));

        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNext(QueryStreamEvent.token("On Friday."))
                .expectNext(QueryStreamEvent.sources(List.of(SOURCE)))
                .expectNext(
                        QueryStreamEvent.repeated(
                                FIRST, SCORER.score("On Friday.", List.of(SOURCE))))
                .verifyComplete();
        verifyNoInteractions(orchestration);
        assertThat(counted(SavedAnswerService.HIT)).isEqualTo(1);
    }

    @Test
    void aSavedAnswerWithNoSourcesSendsNoSourcesEvent() {
        when(store.find("asha", KEY)).thenReturn(Optional.of(saved(null)));

        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNext(QueryStreamEvent.token("On Friday."))
                .expectNext(QueryStreamEvent.repeated(FIRST, null))
                .verifyComplete();
    }

    @Test
    void aNewQuestionIsAnsweredAndKeptBeforeItEnds() {
        when(store.find("asha", KEY)).thenReturn(Optional.empty());
        when(orchestration.stream(any())).thenReturn(answer());

        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNext(QueryStreamEvent.token("On "))
                .expectNext(QueryStreamEvent.token("Friday."))
                .expectNext(QueryStreamEvent.sources(List.of(SOURCE)))
                .expectNext(QueryStreamEvent.done())
                .verifyComplete();
        verify(store).save("asha", KEY, QUESTION, "On Friday.", List.of(SOURCE));
        assertThat(counted(SavedAnswerService.MISS)).isEqualTo(1);
    }

    @Test
    void anAnswerThatIsNotInTheDocumentsIsNotKeptSoANewUploadCanAnswerIt() {
        when(store.find("asha", KEY)).thenReturn(Optional.empty());
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.just(
                                QueryStreamEvent.token("Not in your documents."),
                                QueryStreamEvent.done(Grounding.notFound())));

        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNextCount(2)
                .verifyComplete();
        verify(store, never()).save(anyString(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void aFreshAnswerSkipsTheSavedOneAndReplacesIt() {
        when(orchestration.stream(any())).thenReturn(answer());
        QueryRequest fresh =
                new QueryRequest(QUESTION, null, null, null, null, null, null, Boolean.TRUE);

        StepVerifier.create(service(true).stream(fresh)).expectNextCount(4).verifyComplete();
        verify(store, never()).find(anyString(), any());
        verify(store).save("asha", KEY, QUESTION, "On Friday.", List.of(SOURCE));
    }

    @Test
    void aFollowUpIsAlwaysAnsweredAfreshAndNotKept() {
        QueryRequest followUp =
                request(QUESTION, List.of(new QueryHistoryMessage("user", "Hi")), null);
        when(orchestration.stream(followUp)).thenReturn(answer());

        StepVerifier.create(service(true).stream(followUp)).expectNextCount(4).verifyComplete();
        verifyNoInteractions(store);
    }

    @Test
    void savedAnswersCanBeTurnedOff() {
        QueryRequest request = request(QUESTION, List.of(), null);
        when(orchestration.stream(request)).thenReturn(answer());

        StepVerifier.create(service(false).stream(request)).expectNextCount(4).verifyComplete();
        verifyNoInteractions(store);
    }

    @Test
    void aDatabaseProblemNeverStopsTheAnswer() {
        when(store.find("asha", KEY)).thenThrow(new IllegalStateException("database down"));
        doThrow(new IllegalStateException("database down"))
                .when(store)
                .save(anyString(), any(), anyString(), anyString(), anyList());
        when(orchestration.stream(any())).thenReturn(answer());

        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNextCount(3)
                .expectNext(QueryStreamEvent.done())
                .verifyComplete();
    }

    @Test
    void aFailedOrEmptyAnswerIsNotKept() {
        when(store.find("asha", KEY)).thenReturn(Optional.empty());
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.concat(
                                Flux.just(QueryStreamEvent.token("On")),
                                Flux.error(new IllegalStateException("model stopped"))));
        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNextCount(1)
                .verifyError(IllegalStateException.class);

        when(orchestration.stream(any())).thenReturn(Flux.just(QueryStreamEvent.done()));
        StepVerifier.create(service(true).stream(request(QUESTION, null, null)))
                .expectNext(QueryStreamEvent.done())
                .verifyComplete();

        verify(store, never()).save(anyString(), any(), anyString(), anyString(), anyList());
    }

    @Test
    void theDefaultsDecideTheKeyWhenTheQuestionLeavesThemOut() {
        when(store.find(eq("asha"), any())).thenReturn(Optional.empty());
        when(orchestration.stream(any())).thenReturn(answer());
        QueryRequest spelledOut =
                new QueryRequest(QUESTION, QueryMode.ALL_DOCUMENTS, 5, null, true, null);

        StepVerifier.create(service(true).stream(spelledOut)).expectNextCount(4).verifyComplete();
        verify(store).find("asha", KEY);
    }

    private static QueryRequest request(
            String question, List<QueryHistoryMessage> history, UUID chat) {
        return new QueryRequest(question, null, null, null, null, history, chat);
    }

    private static Flux<QueryStreamEvent> answer() {
        return Flux.just(
                QueryStreamEvent.token("On "),
                QueryStreamEvent.token("Friday."),
                QueryStreamEvent.sources(List.of(SOURCE)),
                QueryStreamEvent.done());
    }

    private static SavedAnswer saved(List<SourceChunk> sources) {
        SavedAnswer answer = new SavedAnswer();
        answer.setAnswer("On Friday.");
        answer.setSources(sources);
        answer.setCreatedAt(FIRST);
        return answer;
    }

    private double counted(String result) {
        return meters.counter(SavedAnswerService.METRIC, SavedAnswerService.RESULT_TAG, result)
                .count();
    }
}
