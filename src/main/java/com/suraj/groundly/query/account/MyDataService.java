package com.suraj.groundly.query.account;

import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * "Download my data" and "delete my data" for the signed-in person. Only a person's own sign-in
 * counts: another service, or a call while login is off, is refused, so the shared local chats can
 * never be wiped this way.
 */
@Service
public class MyDataService {

    static final String ROLES_CLAIM = "roles";
    static final String ROLE_SERVICE = "SERVICE";

    private final MyDataStore store;
    private final Scheduler databaseScheduler;

    public MyDataService(
            MyDataStore store,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler) {
        this.store = store;
        this.databaseScheduler = databaseScheduler;
    }

    public Mono<MyDataExport> export() {
        return asPerson(owner -> () -> store.export(owner));
    }

    public Mono<MyDataDeletion> delete() {
        return asPerson(owner -> () -> store.delete(owner));
    }

    private <T> Mono<T> asPerson(Function<String, Callable<T>> call) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .filter(MyDataService::isPerson)
                .map(JwtAuthenticationToken::getName)
                .switchIfEmpty(Mono.error(() -> new QueryException(ErrorCode.SIGN_IN_REQUIRED)))
                .flatMap(
                        owner ->
                                Mono.fromCallable(call.apply(owner))
                                        .subscribeOn(databaseScheduler));
    }

    private static boolean isPerson(JwtAuthenticationToken token) {
        List<String> roles = token.getToken().getClaimAsStringList(ROLES_CLAIM);
        return roles == null || !roles.contains(ROLE_SERVICE);
    }
}
