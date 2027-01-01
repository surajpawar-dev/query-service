package com.suraj.groundly.query.usage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.JwtMutator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@SpringBootTest(
        properties = {
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test",
            "app.usage.questions-per-day=2",
            "app.query.saved-answers.enabled=false"
        })
@AutoConfigureWebTestClient
class UsageApiTest extends PostgresSupport {

    private static final String STREAM = "/api/v1/query/stream";
    private static final String USAGE = "/api/v1/usage";

    @Autowired private WebTestClient client;
    @Autowired private DailyUsageStore store;
    @MockitoBean private QueryOrchestrationService orchestration;

    @BeforeEach
    void answer() {
        when(orchestration.stream(any()))
                .thenAnswer(
                        call -> Flux.just(QueryStreamEvent.token("Yes."), QueryStreamEvent.done()));
    }

    @Test
    void aPersonCanAskUpToTheLimitAndIsThenToldWhy() {
        JwtMutator meera = as("meera-limit");

        ask(meera).expectStatus().isOk();
        ask(meera).expectStatus().isOk();
        ask(meera)
                .expectStatus()
                .isEqualTo(429)
                .expectHeader()
                .contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("QUESTION_LIMIT_REACHED")
                .jsonPath("$.detail")
                .value(
                        detail ->
                                assertThat(detail.toString())
                                        .contains("all 2 questions")
                                        .contains("after midnight (UTC)"));

        client.mutateWith(meera)
                .get()
                .uri(USAGE)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.questionsToday")
                .isEqualTo(2)
                .jsonPath("$.questionLimit")
                .isEqualTo(2)
                .jsonPath("$.resetsAt")
                .exists();
    }

    @Test
    void oneMorePersonsLimitIsTheirOwn() {
        JwtMutator first = as("first-limit");
        ask(first).expectStatus().isOk();
        ask(first).expectStatus().isOk();

        ask(as("second-limit")).expectStatus().isOk();
    }

    @Test
    void adminsHaveNoLimit() {
        JwtMutator admin =
                mockJwt().jwt(jwt -> jwt.subject("admin-limit").claim("roles", List.of("ADMIN")));

        IntStream.range(0, 4).forEach(i -> ask(admin).expectStatus().isOk());

        client.mutateWith(admin)
                .get()
                .uri(USAGE)
                .exchange()
                .expectBody()
                .jsonPath("$.questionLimit")
                .isEqualTo(0);
    }

    @Test
    void questionsAskedAtTheSameMomentAreAllCountedAndNoneGoPastTheLimit() throws Exception {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Callable<Boolean> count = () -> store.countQuestion("busy-limit", today, 5);
        List<Callable<Boolean>> calls = IntStream.range(0, 12).mapToObj(i -> count).toList();

        long counted;
        try (ExecutorService pool = Executors.newFixedThreadPool(6)) {
            counted =
                    pool.invokeAll(calls).stream()
                            .map(UsageApiTest::result)
                            .filter(Boolean::booleanValue)
                            .count();
        }

        assertThat(counted).isEqualTo(5);
        assertThat(store.questionsOn("busy-limit", today)).isEqualTo(5);
    }

    private WebTestClient.ResponseSpec ask(JwtMutator who) {
        return client.mutateWith(who)
                .post()
                .uri(STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue("{\"question\":\"Is it due?\"}")
                .exchange();
    }

    private static boolean result(Future<Boolean> future) {
        try {
            return future.get();
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static JwtMutator as(String subject) {
        return mockJwt().jwt(jwt -> jwt.subject(subject));
    }
}
