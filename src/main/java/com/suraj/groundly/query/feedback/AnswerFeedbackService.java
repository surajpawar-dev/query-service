package com.suraj.groundly.query.feedback;

import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.dto.AnswerFeedbackResponse;
import com.suraj.groundly.query.dto.FeedbackRating;
import com.suraj.groundly.query.dto.FeedbackRequest;
import com.suraj.groundly.query.dto.PageResponse;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/** Ratings on answers for the signed-in person, with each database call on the database pool. */
@Service
public class AnswerFeedbackService {

    static final String FEEDBACK_METRIC = "query.feedback";
    static final String RATING_TAG = "rating";

    private final AnswerFeedbackStore store;
    private final CurrentUser currentUser;
    private final Scheduler databaseScheduler;
    private final MeterRegistry meterRegistry;

    public AnswerFeedbackService(
            AnswerFeedbackStore store,
            CurrentUser currentUser,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler,
            MeterRegistry meterRegistry) {
        this.store = store;
        this.currentUser = currentUser;
        this.databaseScheduler = databaseScheduler;
        this.meterRegistry = meterRegistry;
    }

    public Mono<AnswerFeedbackResponse> rate(
            UUID conversationId, UUID messageId, FeedbackRequest request) {
        return asOwner(owner -> () -> store.rate(owner, conversationId, messageId, request))
                .doOnNext(
                        saved ->
                                meterRegistry
                                        .counter(FEEDBACK_METRIC, RATING_TAG, saved.rating().name())
                                        .increment());
    }

    public Mono<Void> remove(UUID conversationId, UUID messageId) {
        return asOwner(
                        owner ->
                                () -> {
                                    store.remove(owner, conversationId, messageId);
                                    return Boolean.TRUE;
                                })
                .then();
    }

    public Mono<PageResponse<AnswerFeedbackResponse>> list(
            FeedbackRating rating, Pageable pageable) {
        return asOwner(owner -> () -> PageResponse.from(store.list(owner, rating, pageable)));
    }

    private <T> Mono<T> asOwner(Function<String, Callable<T>> call) {
        return currentUser
                .id()
                .flatMap(
                        owner ->
                                Mono.fromCallable(call.apply(owner))
                                        .subscribeOn(databaseScheduler));
    }
}
