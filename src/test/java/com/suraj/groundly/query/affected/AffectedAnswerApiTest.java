package com.suraj.groundly.query.affected;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.suraj.groundly.query.conversation.ConversationStore;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.entity.SavedAnswer;
import com.suraj.groundly.query.repository.SavedAnswerRepository;
import com.suraj.groundly.query.support.PostgresSupport;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class AffectedAnswerApiTest extends PostgresSupport {

    private static final String AFFECTED = "/api/v1/answers/affected";
    private static final String CHANGED = "Employees may work remotely up to three days a week.";

    @Autowired private WebTestClient client;
    @Autowired private ConversationStore conversations;
    @Autowired private SavedAnswerRepository savedAnswers;

    private static SourceChunk source(UUID documentId, String content) {
        return new SourceChunk(
                documentId, UUID.randomUUID(), 0, content, 0.8, Map.of("pageNumber", 1));
    }

    private void chat(String owner, String question, String answer, SourceChunk source) {
        UUID chat = conversations.create(owner, "New chat").id();
        conversations.recordQuestion(owner, chat, question, null);
        conversations.recordAnswer(owner, chat, answer, List.of(source), null);
    }

    private void saved(String owner, String question, SourceChunk source) {
        SavedAnswer saved = new SavedAnswer();
        saved.setId(UUID.randomUUID());
        saved.setOwnerId(owner);
        saved.setCacheKey(UUID.randomUUID().toString().replace("-", ""));
        saved.setQuestionHash(UUID.randomUUID().toString().replace("-", ""));
        saved.setQuestion(question);
        saved.setAnswer("Three days a week [1].");
        saved.setSources(List.of(source));
        saved.setCreatedAt(Instant.now().truncatedTo(ChronoUnit.MILLIS));
        saved.setExpiresAt(Instant.now().plus(1, ChronoUnit.DAYS));
        savedAnswers.save(saved);
    }

    private JsonNode affected(String owner, UUID documentId) {
        return client.mutateWith(mockJwt().jwt(jwt -> jwt.subject(owner)))
                .post()
                .uri(AFFECTED)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("documentId", documentId, "changedSentences", List.of(CHANGED)))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody(JsonNode.class)
                .returnResult()
                .getResponseBody();
    }

    @Test
    void answersThatUsedTheChangedPartComeFirstAndOthersAreCounted() {
        String owner = "asha-" + UUID.randomUUID();
        UUID document = UUID.randomUUID();
        chat(
                owner,
                "How many days can I work from home?",
                "Up to **three** days a week [1].",
                source(document, "Remote work guide " + CHANGED));
        chat(
                owner,
                "Who approves remote work?",
                "Your manager [1].",
                source(document, "Remote work needs a manager's approval."));
        chat(owner, "Hotel limit?", "180 USD [1].", source(UUID.randomUUID(), CHANGED));
        saved(owner, "How many remote days?", source(document, CHANGED));
        chat("ravi-" + UUID.randomUUID(), "Remote days?", "Three [1].", source(document, CHANGED));

        JsonNode body = affected(owner, document);

        assertThat(body.path("affected").asInt()).isEqualTo(2);
        assertThat(body.path("unaffected").asInt()).isEqualTo(1);
        JsonNode answers = body.path("answers");
        assertThat(answers).hasSize(3);
        assertThat(answers.get(0).path("usedChangedPart").asBoolean()).isTrue();
        assertThat(answers.get(0).path("changedSentence").asText()).isEqualTo(CHANGED);
        assertThat(answers.findValuesAsText("question"))
                .contains(
                        "How many days can I work from home?",
                        "How many remote days?",
                        "Who approves remote work?");
        JsonNode chatAnswer =
                answers.findParents("kind").stream()
                        .filter(
                                a ->
                                        a.path("kind").asText().equals("CHAT")
                                                && a.path("usedChangedPart").asBoolean())
                        .findFirst()
                        .orElseThrow();
        assertThat(chatAnswer.path("title").asText())
                .isEqualTo("How many days can I work from home?");
        assertThat(chatAnswer.path("answer").asText()).isEqualTo("Up to three days a week [1].");
        assertThat(answers.get(2).path("usedChangedPart").asBoolean()).isFalse();
    }

    @Test
    void forgettingRemovesOnlyThatPersonsSavedAnswersFromTheDocument() {
        String owner = "asha-" + UUID.randomUUID();
        UUID document = UUID.randomUUID();
        saved(owner, "How many remote days?", source(document, CHANGED));
        saved(owner, "Hotel limit?", source(UUID.randomUUID(), "Hotels up to 180 USD."));

        client.mutateWith(mockJwt().jwt(jwt -> jwt.subject(owner)))
                .delete()
                .uri(
                        uri ->
                                uri.path("/api/v1/answers/saved")
                                        .queryParam("documentId", document)
                                        .build())
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.forgotten")
                .isEqualTo(1);

        assertThat(affected(owner, document).path("answers")).isEmpty();
        assertThat(savedAnswers.findAll())
                .anyMatch(
                        a ->
                                a.getOwnerId().equals(owner)
                                        && a.getQuestion().equals("Hotel limit?"));
    }

    @Test
    void lookingNeedsSignInAndADocument() {
        client.post()
                .uri(AFFECTED)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("documentId", UUID.randomUUID()))
                .exchange()
                .expectStatus()
                .isUnauthorized();
        client.mutateWith(mockJwt().jwt(jwt -> jwt.subject("asha")))
                .post()
                .uri(AFFECTED)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("changedSentences", List.of()))
                .exchange()
                .expectStatus()
                .isBadRequest();
    }
}
