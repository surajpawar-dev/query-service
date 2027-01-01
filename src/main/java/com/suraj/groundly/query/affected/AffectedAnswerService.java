package com.suraj.groundly.query.affected;

import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * Tells the person which of their answers came from a document that has a new version, so they know
 * which to ask again.
 */
@Slf4j
@Service
public class AffectedAnswerService {

    private final AffectedAnswerStore store;
    private final CurrentUser currentUser;
    private final Scheduler databaseScheduler;

    public AffectedAnswerService(
            AffectedAnswerStore store,
            CurrentUser currentUser,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler) {
        this.store = store;
        this.currentUser = currentUser;
        this.databaseScheduler = databaseScheduler;
    }

    public Mono<AffectedAnswersResponse> find(AffectedAnswersRequest request) {
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                Mono.fromCallable(() -> store.find(owner, request))
                                        .subscribeOn(databaseScheduler))
                .map(AffectedAnswersResponse::of);
    }

    /** Forgets the saved answers built from the document and returns how many there were. */
    public Mono<Integer> forgetSaved(UUID documentId) {
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                Mono.fromCallable(() -> store.forget(owner, documentId))
                                        .subscribeOn(databaseScheduler))
                .doOnNext(
                        count ->
                                log.info(
                                        "Forgot {} saved answers built from document {}",
                                        count,
                                        documentId));
    }
}
