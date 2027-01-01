package com.suraj.groundly.query.watch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@SpringBootTest(
        properties = {
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test",
            "app.query.watches.max-per-person=2"
        })
@AutoConfigureWebTestClient
class AnswerWatchApiTest extends PostgresSupport {

    private static final String WATCHES = "/api/v1/watches";
    private static final String QUESTION = "How many days a week can I work remotely?";
    private static final SourceChunk OLD =
            source("Employees may work remotely up to three days a week.");
    private static final SourceChunk NEW =
            source("Employees may work remotely up to five days a week.");
    private static final Grounding BACKED =
            new Grounding(92, GroundingLevel.STRONG, 1, 1, List.of());

    @Autowired private WebTestClient client;
    @MockitoBean private QueryOrchestrationService orchestration;

    private String owner;

    private static SourceChunk source(String content) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, content, 0.8, Map.of());
    }

    private void documentsSay(SourceChunk passage, String answer) {
        when(orchestration.findSources(any())).thenReturn(Mono.just(List.of(passage)));
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.just(
                                QueryStreamEvent.token(answer),
                                QueryStreamEvent.sources(List.of(passage)),
                                QueryStreamEvent.done(BACKED)));
    }

    private WebTestClient as(String person) {
        return client.mutateWith(mockJwt().jwt(jwt -> jwt.subject(person)));
    }

    private JsonNode watch(String person, String question) {
        return as(person)
                .post()
                .uri(WATCHES)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("question", question))
                .exchange()
                .expectStatus()
                .isCreated()
                .expectBody(JsonNode.class)
                .returnResult()
                .getResponseBody();
    }

    private JsonNode check(String person, boolean force) {
        return as(person)
                .post()
                .uri(WATCHES + "/check?force=" + force)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(JsonNode.class)
                .returnResult()
                .getResponseBody();
    }

    @BeforeEach
    void newPerson() {
        owner = "asha-" + UUID.randomUUID();
    }

    @Test
    void aNewUploadThatChangesTheAnswerIsShownUntilSeen() {
        documentsSay(OLD, "Up to three days a week [1].");
        JsonNode watched = watch(owner, QUESTION);
        assertThat(watched.path("answer").asText()).isEqualTo("Up to three days a week [1].");
        assertThat(watched.path("mode").asText()).isEqualTo("ALL_DOCUMENTS");
        assertThat(watched.path("changed").asBoolean()).isFalse();

        assertThat(check(owner, false).path("checked").asInt()).isZero();
        JsonNode same = check(owner, true);
        assertThat(same.path("checked").asInt()).isEqualTo(1);
        assertThat(same.path("changed").asInt()).isZero();

        documentsSay(NEW, "Up to five days a week [1].");
        JsonNode changed = check(owner, true);
        assertThat(changed.path("changed").asInt()).isEqualTo(1);
        JsonNode view = changed.path("watches").get(0);
        assertThat(view.path("changed").asBoolean()).isTrue();
        assertThat(view.path("answer").asText()).isEqualTo("Up to five days a week [1].");
        assertThat(view.path("previousAnswer").asText()).isEqualTo("Up to three days a week [1].");
        assertThat(view.path("previousSources").get(0).path("content").asText())
                .isEqualTo(OLD.content());
        assertThat(view.path("changedAt").isMissingNode()).isFalse();

        JsonNode seen =
                as(owner)
                        .post()
                        .uri(WATCHES + "/" + view.path("id").asText() + "/seen")
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody(JsonNode.class)
                        .returnResult()
                        .getResponseBody();
        assertThat(seen.path("changed").asBoolean()).isFalse();
        assertThat(seen.path("previousAnswer").asText()).isEqualTo("Up to three days a week [1].");
    }

    @Test
    void otherPassagesThatGiveTheSameWordsAreNotAChange() {
        documentsSay(OLD, "Up to three days a week [1].");
        watch(owner, QUESTION);

        documentsSay(
                source("Staff may work remotely up to three days a week."),
                "Up to three days a week [2].");
        JsonNode result = check(owner, true);

        assertThat(result.path("changed").asInt()).isZero();
        assertThat(result.path("watches").get(0).path("previousAnswer").isMissingNode()).isTrue();
    }

    @Test
    void aQuestionThatCannotBeCheckedKeepsItsAnswer() {
        documentsSay(OLD, "Up to three days a week [1].");
        watch(owner, QUESTION);

        when(orchestration.findSources(any()))
                .thenReturn(Mono.error(new IllegalStateException("search is down")));
        JsonNode result = check(owner, true);

        assertThat(result.path("checked").asInt()).isEqualTo(1);
        assertThat(result.path("watches").get(0).path("answer").asText())
                .isEqualTo("Up to three days a week [1].");
    }

    @Test
    void eachPersonSeesAndChangesOnlyTheirOwnWithinTheLimit() {
        documentsSay(OLD, "Up to three days a week [1].");
        String id = watch(owner, QUESTION).path("id").asText();
        watch(owner, "Is home internet paid?");
        as(owner)
                .post()
                .uri(WATCHES)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("question", "One too many?"))
                .exchange()
                .expectStatus()
                .isEqualTo(409)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("WATCH_LIMIT_REACHED");

        String other = "ravi-" + UUID.randomUUID();
        as(other).get().uri(WATCHES).exchange().expectStatus().isOk().expectBody().json("[]");
        as(other).post().uri(WATCHES + "/" + id + "/seen").exchange().expectStatus().isNotFound();
        as(other).delete().uri(WATCHES + "/" + id).exchange().expectStatus().isNotFound();

        as(owner).delete().uri(WATCHES + "/" + id).exchange().expectStatus().isNoContent();
        as(owner)
                .get()
                .uri(WATCHES)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.length()")
                .isEqualTo(1);
    }

    @Test
    void aBlankQuestionIsRefusedAndSignInIsNeeded() {
        as(owner)
                .post()
                .uri(WATCHES)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("question", " "))
                .exchange()
                .expectStatus()
                .isBadRequest();
        client.get().uri(WATCHES).exchange().expectStatus().isUnauthorized();
    }
}
