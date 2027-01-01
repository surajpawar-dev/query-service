package com.suraj.groundly.query.usage;

import com.suraj.groundly.query.config.UsageLimitProperties;
import com.suraj.groundly.query.conversation.DatabaseSchedulerConfig;
import com.suraj.groundly.query.dto.QuestionUsageResponse;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Scheduler;

/**
 * Keeps each signed-in person within their daily question limit. Admins, other services and
 * everyone while sign-in is off are not limited, and neither is anyone while the limit is 0.
 */
@Slf4j
@Service
public class QuestionLimitService {

    static final String ROLES_CLAIM = "roles";
    private static final Set<String> UNLIMITED_ROLES = Set.of("ADMIN", "SERVICE");

    private final DailyUsageStore store;
    private final UsageLimitProperties limits;
    private final Clock clock;
    private final Scheduler databaseScheduler;

    public QuestionLimitService(
            DailyUsageStore store,
            UsageLimitProperties limits,
            Clock clock,
            @Qualifier(DatabaseSchedulerConfig.DATABASE_SCHEDULER) Scheduler databaseScheduler) {
        this.store = store;
        this.limits = limits;
        this.clock = clock;
        this.databaseScheduler = databaseScheduler;
    }

    /**
     * Counts the caller's question, or fails with {@link ErrorCode#QUESTION_LIMIT_REACHED} when
     * they have asked all they may today.
     */
    public Mono<Void> countQuestion() {
        if (limits.questionsPerDay() == 0) {
            return Mono.empty();
        }
        return limitedPerson()
                .flatMap(
                        owner ->
                                Mono.fromCallable(
                                                () ->
                                                        store.countQuestion(
                                                                owner,
                                                                today(),
                                                                limits.questionsPerDay()))
                                        .subscribeOn(databaseScheduler))
                .filter(counted -> !counted)
                .flatMap(refused -> Mono.error(limitReached()));
    }

    /** Where the caller stands today. Callers without a limit see it as 0. */
    public Mono<QuestionUsageResponse> usage() {
        return limitedPerson()
                .flatMap(
                        owner ->
                                Mono.fromCallable(() -> store.questionsOn(owner, today()))
                                        .subscribeOn(databaseScheduler)
                                        .map(
                                                asked ->
                                                        new QuestionUsageResponse(
                                                                asked,
                                                                limits.questionsPerDay(),
                                                                resetsAt())))
                .defaultIfEmpty(new QuestionUsageResponse(0, 0, resetsAt()));
    }

    private Mono<String> limitedPerson() {
        return ReactiveSecurityContextHolder.getContext()
                .mapNotNull(context -> context.getAuthentication())
                .filter(JwtAuthenticationToken.class::isInstance)
                .cast(JwtAuthenticationToken.class)
                .filter(token -> !unlimited(token))
                .map(JwtAuthenticationToken::getName);
    }

    private static boolean unlimited(JwtAuthenticationToken token) {
        List<String> roles = token.getToken().getClaimAsStringList(ROLES_CLAIM);
        return roles != null && roles.stream().anyMatch(UNLIMITED_ROLES::contains);
    }

    private QueryException limitReached() {
        log.info("Question refused: daily limit reached limit={}", limits.questionsPerDay());
        return new QueryException(
                ErrorCode.QUESTION_LIMIT_REACHED,
                "You have asked all "
                        + limits.questionsPerDay()
                        + " questions you can today. You can ask again after midnight ("
                        + limits.timeZone().getId()
                        + ").");
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(limits.timeZone()));
    }

    private Instant resetsAt() {
        return today().plusDays(1).atStartOfDay(limits.timeZone()).toInstant();
    }
}
