package com.suraj.groundly.query.savedanswer;

import com.suraj.groundly.query.config.EmbeddingServiceProperties;
import com.suraj.groundly.query.config.QueryProperties;
import com.suraj.groundly.query.config.SavedAnswerProperties;
import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.grounding.GroundingScorer;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * Gives a saved answer again when the same person asks the same question, with no search and no
 * model call, and keeps each new answer for next time. Follow-up questions are always answered
 * afresh, since their answer depends on the messages before them. A saved answer that cannot be
 * read or kept never stops the answer; the question is simply answered afresh.
 */
@Slf4j
@Service
public class SavedAnswerService {

    static final String METRIC = "query.saved_answers";
    static final String RESULT_TAG = "result";
    static final String HIT = "hit";
    static final String MISS = "miss";

    private final QueryOrchestrationService orchestration;
    private final SavedAnswerStore store;
    private final CurrentUser currentUser;
    private final Scheduler databaseScheduler;
    private final MeterRegistry meterRegistry;
    private final SavedAnswerProperties properties;
    private final EmbeddingServiceProperties embeddingProperties;
    private final QueryProperties queryProperties;
    private final GroundingScorer groundingScorer;

    public SavedAnswerService(
            QueryOrchestrationService orchestration,
            SavedAnswerStore store,
            CurrentUser currentUser,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler,
            MeterRegistry meterRegistry,
            SavedAnswerProperties properties,
            EmbeddingServiceProperties embeddingProperties,
            QueryProperties queryProperties,
            GroundingScorer groundingScorer) {
        this.orchestration = orchestration;
        this.store = store;
        this.currentUser = currentUser;
        this.databaseScheduler = databaseScheduler;
        this.meterRegistry = meterRegistry;
        this.properties = properties;
        this.embeddingProperties = embeddingProperties;
        this.queryProperties = queryProperties;
        this.groundingScorer = groundingScorer;
    }

    public Flux<QueryStreamEvent> stream(QueryRequest request) {
        if (!properties.enabled() || isFollowUp(request)) {
            return orchestration.stream(request);
        }
        SavedAnswerKey key = keyOf(request);
        return currentUser
                .id()
                .flatMapMany(
                        owner -> {
                            Mono<Optional<SavedAnswer>> saved =
                                    request.wantsFreshAnswer()
                                            ? Mono.just(Optional.empty())
                                            : find(owner, key);
                            return saved.flatMapMany(
                                    found -> {
                                        count(found.isPresent() ? HIT : MISS);
                                        return found.map(this::replay)
                                                .orElseGet(
                                                        () -> answerAndKeep(owner, key, request));
                                    });
                        });
    }

    private Mono<Optional<SavedAnswer>> find(String owner, SavedAnswerKey key) {
        return Mono.fromCallable(() -> store.find(owner, key))
                .subscribeOn(databaseScheduler)
                .onErrorResume(
                        error -> {
                            log.warn("Could not read saved answers, answering afresh", error);
                            return Mono.just(Optional.empty());
                        });
    }

    private Flux<QueryStreamEvent> replay(SavedAnswer saved) {
        List<SourceChunk> sources = saved.getSources() == null ? List.of() : saved.getSources();
        Flux<QueryStreamEvent> sourceEvents =
                sources.isEmpty() ? Flux.empty() : Flux.just(QueryStreamEvent.sources(sources));
        return Flux.just(QueryStreamEvent.token(saved.getAnswer()))
                .concatWith(sourceEvents)
                .concatWithValues(
                        QueryStreamEvent.repeated(
                                saved.getCreatedAt(),
                                groundingScorer.score(saved.getAnswer(), sources)));
    }

    private Flux<QueryStreamEvent> answerAndKeep(
            String owner, SavedAnswerKey key, QueryRequest request) {
        return Flux.defer(
                () -> {
                    StringBuilder answer = new StringBuilder();
                    List<SourceChunk> sources = new ArrayList<>();
                    return orchestration.stream(request)
                            .concatMap(
                                    event -> {
                                        collect(event, answer, sources);
                                        if (!event.isDone()
                                                || answer.isEmpty()
                                                || event.notInDocuments()) {
                                            return Mono.just(event);
                                        }
                                        return keep(owner, key, request, answer, sources)
                                                .thenReturn(event);
                                    });
                });
    }

    private Mono<Void> keep(
            String owner,
            SavedAnswerKey key,
            QueryRequest request,
            StringBuilder answer,
            List<SourceChunk> sources) {
        return Mono.<Void>fromRunnable(
                        () ->
                                store.save(
                                        owner, key, request.question(), answer.toString(), sources))
                .subscribeOn(databaseScheduler)
                .onErrorResume(
                        error -> {
                            log.warn("Could not keep the answer for repeat questions", error);
                            return Mono.empty();
                        });
    }

    private static void collect(
            QueryStreamEvent event, StringBuilder answer, List<SourceChunk> sources) {
        if (QueryStreamEvent.TYPE_TOKEN.equals(event.type()) && event.content() != null) {
            answer.append(event.content());
        } else if (QueryStreamEvent.TYPE_SOURCES.equals(event.type()) && event.sources() != null) {
            sources.addAll(event.sources());
        }
    }

    private SavedAnswerKey keyOf(QueryRequest request) {
        int topK = request.topK() == null ? embeddingProperties.defaultTopK() : request.topK();
        boolean includeSources =
                request.includeSources() == null
                        ? queryProperties.includeSourcesByDefault()
                        : request.includeSources();
        return SavedAnswerKey.of(
                request.question(), request.mode(), topK, includeSources, request.documentIds());
    }

    private static boolean isFollowUp(QueryRequest request) {
        return request.history() != null && !request.history().isEmpty();
    }

    private void count(String result) {
        meterRegistry.counter(METRIC, RESULT_TAG, result).increment();
    }
}
