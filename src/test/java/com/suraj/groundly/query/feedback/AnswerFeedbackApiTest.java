package com.suraj.groundly.query.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.repository.AnswerFeedbackRepository;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
import io.micrometer.core.instrument.MeterRegistry;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.JwtMutator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class AnswerFeedbackApiTest extends PostgresSupport {

    private static final String CHATS = "/api/v1/conversations";
    private static final String FEEDBACK = "/api/v1/feedback";
    private static final String STREAM = "/api/v1/query/stream";

    @Autowired private WebTestClient client;
    @Autowired private AnswerFeedbackRepository feedbackRepository;
    @Autowired private MeterRegistry meterRegistry;
    @MockitoBean private QueryOrchestrationService orchestration;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void anAnswerCanBeRatedAndTheRatingChanged() throws IOException {
        JwtMutator asha = as("asha");
        UUID chat = create(asha);
        UUID answer = ask(asha, chat, "When is the fee due?", source(0.42), source(0.87));
        double downsBefore = counted("DOWN");

        JsonNode up = rate(asha, chat, answer, Map.of("rating", "UP"), HttpStatus.OK);
        assertThat(up.path("rating").asText()).isEqualTo("UP");
        assertThat(up.path("question").asText()).isEqualTo("When is the fee due?");
        assertThat(up.path("answer").asText()).isEqualTo("Friday.");
        assertThat(up.path("sources")).hasSize(2);
        assertThat(up.path("topScore").asDouble()).isEqualTo(0.87);
        assertThat(up.path("comment").isNull()).isTrue();

        JsonNode down =
                rate(
                        asha,
                        chat,
                        answer,
                        Map.of("rating", "DOWN", "comment", "  It is due on Monday. "),
                        HttpStatus.OK);
        assertThat(down.path("rating").asText()).isEqualTo("DOWN");
        assertThat(down.path("comment").asText()).isEqualTo("It is due on Monday.");
        assertThat(feedbackRepository.findByMessageId(answer)).isPresent();
        assertThat(counted("DOWN")).isEqualTo(downsBefore + 1);
    }

    @Test
    void aRatingShowsOnTheChatCanBeListedAndCanBeTakenBack() throws IOException {
        JwtMutator asha = as("asha-4");
        UUID chat = create(asha);
        UUID answer = ask(asha, chat, "When is the fee due?", source(0.6));
        rate(asha, chat, answer, Map.of("rating", "DOWN"), HttpStatus.OK);

        JsonNode messages = read(asha, chat).path("messages");
        assertThat(messages.get(0).has("feedback")).isFalse();
        assertThat(messages.get(1).path("feedback").asText()).isEqualTo("DOWN");

        JsonNode downs = list(asha, "?rating=DOWN");
        assertThat(downs.path("totalElements").asLong()).isEqualTo(1);
        assertThat(downs.path("content").get(0).path("messageId").asText())
                .isEqualTo(answer.toString());
        assertThat(list(asha, "?rating=UP").path("totalElements").asLong()).isZero();
        assertThat(list(asha, "").path("totalElements").asLong()).isEqualTo(1);

        remove(asha, chat, answer, HttpStatus.NO_CONTENT);
        remove(asha, chat, answer, HttpStatus.NO_CONTENT);
        assertThat(read(asha, chat).path("messages").get(1).has("feedback")).isFalse();
        assertThat(feedbackRepository.findByMessageId(answer)).isEmpty();
    }

    @Test
    void onlyTheChatsOwnerCanRateAndOnlyAnswersCanBeRated() throws IOException {
        JwtMutator asha = as("asha-2");
        UUID chat = create(asha);
        UUID answer = ask(asha, chat, "Is parking free?");
        UUID question =
                UUID.fromString(read(asha, chat).path("messages").get(0).path("id").asText());
        Map<String, String> up = Map.of("rating", "UP");

        assertThat(rate(as("ravi"), chat, answer, up, HttpStatus.NOT_FOUND).path("code").asText())
                .isEqualTo("CONVERSATION_NOT_FOUND");
        assertThat(rate(asha, chat, question, up, HttpStatus.BAD_REQUEST).path("code").asText())
                .isEqualTo("NOT_AN_ANSWER");
        assertThat(
                        rate(asha, chat, UUID.randomUUID(), up, HttpStatus.NOT_FOUND)
                                .path("code")
                                .asText())
                .isEqualTo("ANSWER_NOT_FOUND");
        remove(as("ravi"), chat, answer, HttpStatus.NOT_FOUND);
        rate(asha, chat, answer, Map.of("rating", "MAYBE"), HttpStatus.BAD_REQUEST);
        rate(asha, chat, answer, Map.of(), HttpStatus.BAD_REQUEST);
        rate(
                asha,
                chat,
                answer,
                Map.of("rating", "UP", "comment", "x".repeat(1001)),
                HttpStatus.BAD_REQUEST);
        assertThat(list(as("ravi"), "").path("totalElements").asLong()).isZero();
    }

    @Test
    void deletingAChatRemovesTheRatingsOnItsAnswers() throws IOException {
        JwtMutator asha = as("asha-3");
        UUID chat = create(asha);
        UUID answer = ask(asha, chat, "Who signs the lease?");
        rate(asha, chat, answer, Map.of("rating", "UP"), HttpStatus.OK);

        client.mutateWith(asha)
                .delete()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNoContent();

        assertThat(feedbackRepository.findByMessageId(answer)).isEmpty();
    }

    @Test
    void ratingsNeedAToken() {
        client.get().uri(FEEDBACK).exchange().expectStatus().isUnauthorized();
    }

    private double counted(String rating) {
        var counter =
                meterRegistry
                        .find(AnswerFeedbackService.FEEDBACK_METRIC)
                        .tag(AnswerFeedbackService.RATING_TAG, rating)
                        .counter();
        return counter == null ? 0 : counter.count();
    }

    private UUID create(JwtMutator who) throws IOException {
        byte[] body =
                client.mutateWith(who)
                        .post()
                        .uri(CHATS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(Map.of())
                        .exchange()
                        .expectStatus()
                        .isCreated()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return UUID.fromString(mapper.readTree(body).path("id").asText());
    }

    private UUID ask(JwtMutator who, UUID chat, String question, SourceChunk... sources)
            throws IOException {
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.just(
                                QueryStreamEvent.token("Friday."),
                                QueryStreamEvent.sources(List.of(sources)),
                                QueryStreamEvent.done()));
        List<String> data =
                client.mutateWith(who)
                        .post()
                        .uri(STREAM)
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.TEXT_EVENT_STREAM)
                        .bodyValue(Map.of("question", question, "conversationId", chat))
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .returnResult(String.class)
                        .getResponseBody()
                        .collectList()
                        .block();
        JsonNode done = mapper.readTree(data.get(data.size() - 1));
        return UUID.fromString(done.path("messageId").asText());
    }

    private JsonNode rate(
            JwtMutator who, UUID chat, UUID message, Map<String, String> body, HttpStatus status)
            throws IOException {
        byte[] response =
                client.mutateWith(who)
                        .put()
                        .uri(CHATS + "/" + chat + "/messages/" + message + "/feedback")
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(body)
                        .exchange()
                        .expectStatus()
                        .isEqualTo(status)
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(response);
    }

    private void remove(JwtMutator who, UUID chat, UUID message, HttpStatus status) {
        client.mutateWith(who)
                .delete()
                .uri(CHATS + "/" + chat + "/messages/" + message + "/feedback")
                .exchange()
                .expectStatus()
                .isEqualTo(status);
    }

    private JsonNode read(JwtMutator who, UUID chat) throws IOException {
        return get(who, CHATS + "/" + chat);
    }

    private JsonNode list(JwtMutator who, String query) throws IOException {
        return get(who, FEEDBACK + query);
    }

    private JsonNode get(JwtMutator who, String uri) throws IOException {
        byte[] body =
                client.mutateWith(who)
                        .get()
                        .uri(uri)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(body);
    }

    private static SourceChunk source(double score) {
        return new SourceChunk(UUID.randomUUID(), UUID.randomUUID(), 0, "Fees", score, Map.of());
    }

    /**
     * Users of their own, so an answer saved for the same question by another test class never
     * replays here.
     */
    private static JwtMutator as(String subject) {
        return mockJwt().jwt(jwt -> jwt.subject("feedback-" + subject));
    }
}
