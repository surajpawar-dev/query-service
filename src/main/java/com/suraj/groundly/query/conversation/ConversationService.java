package com.suraj.groundly.query.conversation;

import com.suraj.groundly.query.dto.ChatScope;
import com.suraj.groundly.query.dto.ConversationDetail;
import com.suraj.groundly.query.dto.ConversationSearchHit;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.PageResponse;
import com.suraj.groundly.query.dto.QueryHistoryMessage;
import com.suraj.groundly.query.dto.SourceChunk;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/** The signed-in person's saved chats, with each database call on the database pool. */
@Service
public class ConversationService {

    private final ConversationStore store;
    private final ConversationSearch search;
    private final CurrentUser currentUser;
    private final Scheduler databaseScheduler;

    public ConversationService(
            ConversationStore store,
            ConversationSearch search,
            CurrentUser currentUser,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler) {
        this.store = store;
        this.search = search;
        this.currentUser = currentUser;
        this.databaseScheduler = databaseScheduler;
    }

    public Mono<PageResponse<ConversationSummary>> list(Pageable pageable) {
        return asOwner(owner -> () -> PageResponse.from(store.list(owner, pageable)));
    }

    public Mono<List<ConversationSearchHit>> search(String query, int limit) {
        return asOwner(owner -> () -> search.search(owner, query, limit));
    }

    public Mono<ConversationSummary> create(String title) {
        return asOwner(owner -> () -> store.create(owner, title));
    }

    public Mono<ConversationDetail> get(UUID conversationId) {
        return asOwner(owner -> () -> store.get(owner, conversationId));
    }

    public Mono<ConversationSummary> rename(UUID conversationId, String title) {
        return asOwner(owner -> () -> store.rename(owner, conversationId, title));
    }

    public Mono<Void> delete(UUID conversationId) {
        return asOwner(
                        owner ->
                                () -> {
                                    store.delete(owner, conversationId);
                                    return Boolean.TRUE;
                                })
                .then();
    }

    public Mono<List<QueryHistoryMessage>> recordQuestion(
            UUID conversationId, String question, ChatScope scope) {
        return asOwner(owner -> () -> store.recordQuestion(owner, conversationId, question, scope));
    }

    public Mono<UUID> recordAnswer(
            UUID conversationId, String answer, List<SourceChunk> sources, Grounding grounding) {
        return asOwner(
                owner ->
                        () ->
                                store.recordAnswer(
                                        owner, conversationId, answer, sources, grounding));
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
