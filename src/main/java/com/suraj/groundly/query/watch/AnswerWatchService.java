package com.suraj.groundly.query.watch;

import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.QueryMode;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.AnswerWatch;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * Watched questions: answers a question when it is first watched, and on each check looks up the
 * passages it would be answered from. When they differ from last time, it answers again and keeps
 * the change for the person to see. Checks run with the person's sign-in, so they see exactly the
 * documents the person can see.
 */
@Slf4j
@Service
public class AnswerWatchService {

    static final String METRIC = "query.watches.checked";
    static final String OUTCOME_TAG = "outcome";
    static final String SAME = "same";
    static final String CHANGED = "changed";
    static final String REFRESHED = "refreshed";
    static final String FAILED = "failed";

    private final QueryOrchestrationService orchestration;
    private final AnswerWatchStore store;
    private final CurrentUser currentUser;
    private final Scheduler databaseScheduler;
    private final MeterRegistry meterRegistry;

    public AnswerWatchService(
            QueryOrchestrationService orchestration,
            AnswerWatchStore store,
            CurrentUser currentUser,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler,
            MeterRegistry meterRegistry) {
        this.orchestration = orchestration;
        this.store = store;
        this.currentUser = currentUser;
        this.databaseScheduler = databaseScheduler;
        this.meterRegistry = meterRegistry;
    }

    public Mono<List<WatchView>> list() {
        return currentUser.id().flatMap(owner -> db(() -> views(owner)));
    }

    /** Watches a question, answering it now so there is something to compare with later. */
    public Mono<WatchView> watch(WatchRequest request) {
        QueryRequest question =
                new QueryRequest(
                        request.question().strip(),
                        request.modeOrDefault(),
                        null,
                        request.documentIds(),
                        true,
                        List.of());
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                db(() -> {
                                            store.ensureRoom(owner);
                                            return owner;
                                        })
                                        .then(answer(question))
                                        .flatMap(
                                                answer ->
                                                        db(
                                                                () ->
                                                                        store.create(
                                                                                owner, request,
                                                                                answer))))
                .map(WatchView::of);
    }

    public Mono<Void> stop(UUID id) {
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                db(
                                        () -> {
                                            store.delete(owner, id);
                                            return id;
                                        }))
                .then();
    }

    public Mono<WatchView> markSeen(UUID id) {
        return currentUser
                .id()
                .flatMap(owner -> db(() -> store.markSeen(owner, id)))
                .map(WatchView::of);
    }

    /**
     * Looks at the person's watched questions again, one at a time, and returns them all. A
     * question that can't be checked now keeps its last answer and is tried again on the next
     * check.
     *
     * @param force looks at every question, not only those not looked at lately
     */
    public Mono<WatchCheckResponse> check(boolean force) {
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                db(() -> store.due(owner, force))
                                        .flatMap(
                                                due ->
                                                        Flux.fromIterable(due)
                                                                .concatMap(this::checkOne)
                                                                .then(db(() -> views(owner)))
                                                                .map(
                                                                        views ->
                                                                                WatchCheckResponse
                                                                                        .of(
                                                                                                views,
                                                                                                due
                                                                                                        .size()))));
    }

    private Mono<String> checkOne(AnswerWatch watch) {
        QueryRequest question = requestOf(watch);
        return orchestration
                .findSources(question)
                .map(AnswerFingerprint::ofSources)
                .flatMap(
                        fingerprint ->
                                fingerprint.equals(watch.getFingerprint())
                                        ? db(
                                                () -> {
                                                    store.markChecked(watch.getId());
                                                    return SAME;
                                                })
                                        : answer(question)
                                                .flatMap(
                                                        answer ->
                                                                db(
                                                                        () ->
                                                                                store.record(
                                                                                                watch
                                                                                                        .getId(),
                                                                                                answer)
                                                                                        ? CHANGED
                                                                                        : REFRESHED)))
                .onErrorResume(
                        error -> {
                            log.warn(
                                    "Could not check watched question {}: {}",
                                    watch.getId(),
                                    error.getMessage());
                            return Mono.just(FAILED);
                        })
                .doOnNext(
                        outcome -> meterRegistry.counter(METRIC, OUTCOME_TAG, outcome).increment());
    }

    /** Writes the answer in full, as the person would get it, with no saved copy used. */
    private Mono<WatchedAnswer> answer(QueryRequest question) {
        return orchestration.stream(question)
                .reduce(new Collected(), Collected::add)
                .map(Collected::toAnswer);
    }

    private static QueryRequest requestOf(AnswerWatch watch) {
        return new QueryRequest(
                watch.getQuestion(),
                QueryMode.valueOf(watch.getMode()),
                null,
                watch.getDocumentIds(),
                true,
                List.of());
    }

    private List<WatchView> views(String owner) {
        return store.list(owner).stream().map(WatchView::of).toList();
    }

    private <T> Mono<T> db(Callable<T> work) {
        return Mono.fromCallable(work).subscribeOn(databaseScheduler);
    }

    /** The parts of a streamed answer, gathered as they arrive. */
    private static final class Collected {
        private final StringBuilder text = new StringBuilder();
        private List<SourceChunk> sources = List.of();
        private Grounding grounding;

        Collected add(QueryStreamEvent event) {
            if (QueryStreamEvent.TYPE_TOKEN.equals(event.type()) && event.content() != null) {
                text.append(event.content());
            } else if (QueryStreamEvent.TYPE_SOURCES.equals(event.type())
                    && event.sources() != null) {
                sources = event.sources();
            } else if (event.isDone()) {
                grounding = event.grounding();
            }
            return this;
        }

        WatchedAnswer toAnswer() {
            return new WatchedAnswer(text.toString().strip(), sources, grounding);
        }
    }
}
