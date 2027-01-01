package com.suraj.groundly.query.share;

import com.suraj.groundly.query.config.SecurityProperties;
import com.suraj.groundly.query.conversation.CurrentUser;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.dto.ConversationSummary;
import com.suraj.groundly.query.dto.ShareAudience;
import com.suraj.groundly.query.dto.ShareLinkResponse;
import com.suraj.groundly.query.dto.SharedChatView;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/** Share links, run off the event loop. */
@Service
public class ShareService {

    private final SharedChatStore store;
    private final CurrentUser currentUser;
    private final SecurityProperties security;
    private final Scheduler databaseScheduler;

    public ShareService(
            SharedChatStore store,
            CurrentUser currentUser,
            SecurityProperties security,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler) {
        this.store = store;
        this.currentUser = currentUser;
        this.security = security;
        this.databaseScheduler = databaseScheduler;
    }

    public Mono<ShareLinkResponse> share(UUID conversationId, ShareAudience audience) {
        return asOwner(owner -> () -> store.share(owner, conversationId, audience));
    }

    public Mono<ShareLinkResponse> forConversation(UUID conversationId) {
        return asOwner(owner -> () -> store.forConversation(owner, conversationId));
    }

    public Mono<List<ShareLinkResponse>> list() {
        return asOwner(owner -> () -> store.list(owner));
    }

    public Mono<ShareLinkResponse> changeAudience(String token, ShareAudience audience) {
        return asOwner(owner -> () -> store.changeAudience(owner, token, audience));
    }

    public Mono<Void> revoke(String token) {
        return asOwner(
                        owner ->
                                () -> {
                                    store.revoke(owner, token);
                                    return Boolean.TRUE;
                                })
                .then();
    }

    /** The shared chat, for whoever opened the link. */
    public Mono<SharedChatView> view(String token) {
        return signedIn()
                .flatMap(
                        signedIn ->
                                Mono.fromCallable(() -> store.view(token, signedIn))
                                        .subscribeOn(databaseScheduler));
    }

    /** Copies the shared chat into the viewer's own chats. The route needs a sign-in. */
    public Mono<ConversationSummary> continueChat(String token) {
        return asOwner(viewer -> () -> store.copyToOwnChats(viewer, token));
    }

    /** Signed in means a valid token came with the request, or login is off altogether. */
    private Mono<Boolean> signedIn() {
        if (!security.enabled()) {
            return Mono.just(Boolean.TRUE);
        }
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .map(JwtAuthenticationToken.class::isInstance)
                .defaultIfEmpty(Boolean.FALSE);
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
