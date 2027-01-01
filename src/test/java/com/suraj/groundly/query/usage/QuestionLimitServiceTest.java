package com.suraj.groundly.query.usage;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.suraj.groundly.query.config.UsageLimitProperties;
import com.suraj.groundly.query.dto.QuestionUsageResponse;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.test.StepVerifier;

class QuestionLimitServiceTest {

    private static final Instant NOW = Instant.parse("2026-12-31T20:00:00Z");
    private static final LocalDate TODAY = LocalDate.parse("2026-12-31");

    private final DailyUsageStore store = mock(DailyUsageStore.class);

    @Test
    void aQuestionWithinTheLimitIsCounted() {
        when(store.countQuestion("asha", TODAY, 3)).thenReturn(true);

        StepVerifier.create(signedIn(service(3).countQuestion(), "asha", null)).verifyComplete();
    }

    @Test
    void aQuestionPastTheLimitFailsWithAClearMessage() {
        when(store.countQuestion("asha", TODAY, 3)).thenReturn(false);

        StepVerifier.create(signedIn(service(3).countQuestion(), "asha", null))
                .expectErrorSatisfies(
                        error -> {
                            org.assertj.core.api.Assertions.assertThat(error)
                                    .isInstanceOf(QueryException.class)
                                    .hasMessageContaining("all 3 questions");
                            org.assertj.core.api.Assertions.assertThat(
                                            ((QueryException) error).errorCode())
                                    .isEqualTo(ErrorCode.QUESTION_LIMIT_REACHED);
                        })
                .verify();
    }

    @Test
    void nobodyIsLimitedWhileTheLimitIsZeroOrSignInIsOff() {
        StepVerifier.create(signedIn(service(0).countQuestion(), "asha", null)).verifyComplete();
        StepVerifier.create(service(3).countQuestion()).verifyComplete();
        verifyNoInteractions(store);
    }

    @Test
    void adminsAndServicesAreNotLimited() {
        StepVerifier.create(signedIn(service(3).countQuestion(), "root", List.of("ADMIN")))
                .verifyComplete();
        StepVerifier.create(signedIn(service(3).countQuestion(), "svc", List.of("SERVICE")))
                .verifyComplete();
        verifyNoInteractions(store);
    }

    @Test
    void usageShowsTodaysCountAndWhenItResets() {
        when(store.questionsOn("asha", TODAY)).thenReturn(7);

        StepVerifier.create(signedIn(service(300).usage(), "asha", List.of("USER")))
                .expectNext(
                        new QuestionUsageResponse(7, 300, Instant.parse("2027-01-01T00:00:00Z")))
                .verifyComplete();
    }

    @Test
    void callersWithoutALimitSeeZero() {
        StepVerifier.create(service(300).usage())
                .expectNext(new QuestionUsageResponse(0, 0, Instant.parse("2027-01-01T00:00:00Z")))
                .verifyComplete();
    }

    @Test
    void theDayFollowsTheConfiguredTimeZone() {
        when(store.questionsOn(any(), any())).thenReturn(1);
        when(store.countQuestion(any(), any(), anyInt())).thenReturn(true);
        QuestionLimitService india =
                new QuestionLimitService(
                        store,
                        new UsageLimitProperties(300, ZoneId.of("Asia/Kolkata")),
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        Schedulers.immediate());

        StepVerifier.create(signedIn(india.usage(), "asha", null))
                .expectNext(
                        new QuestionUsageResponse(1, 300, Instant.parse("2027-01-01T18:30:00Z")))
                .verifyComplete();
    }

    private QuestionLimitService service(int limit) {
        return new QuestionLimitService(
                store,
                new UsageLimitProperties(limit, ZoneOffset.UTC),
                Clock.fixed(NOW, ZoneOffset.UTC),
                Schedulers.immediate());
    }

    private static <T> Mono<T> signedIn(Mono<T> call, String subject, List<String> roles) {
        Jwt.Builder jwt =
                Jwt.withTokenValue("t").header("alg", "RS256").subject(subject).issuedAt(NOW);
        if (roles != null) {
            jwt.claim(QuestionLimitService.ROLES_CLAIM, roles);
        }
        return call.contextWrite(
                ReactiveSecurityContextHolder.withAuthentication(
                        new JwtAuthenticationToken(jwt.build())));
    }
}
