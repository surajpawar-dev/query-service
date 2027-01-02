package com.suraj.groundly.query.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.repository.ConversationRepository;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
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
class MyDataApiTest extends PostgresSupport {

    private static final String CHATS = "/api/v1/conversations";
    private static final String STREAM = "/api/v1/query/stream";
    private static final String MY_DATA = "/api/v1/me/data";

    @Autowired private WebTestClient client;
    @Autowired private ConversationRepository conversations;
    @MockitoBean private QueryOrchestrationService orchestration;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void aPersonCanDownloadAndThenDeleteAllOfTheirChats() throws IOException {
        JwtMutator asha = as("mydata-asha");
        JwtMutator ravi = as("mydata-ravi");
        UUID chat = create(asha);
        UUID answer = ask(asha, chat, "When is the fee due?");
        client.mutateWith(asha)
                .put()
                .uri(CHATS + "/" + chat + "/messages/" + answer + "/feedback")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("rating", "UP"))
                .exchange()
                .expectStatus()
                .isOk();
        UUID ravisChat = create(ravi);

        JsonNode export = export(asha, HttpStatus.OK);
        assertThat(export.path("chats")).hasSize(1);
        JsonNode messages = export.path("chats").get(0).path("messages");
        assertThat(messages).hasSize(2);
        assertThat(messages.get(0).path("content").asText()).isEqualTo("When is the fee due?");
        assertThat(messages.get(1).path("content").asText()).isEqualTo("Friday.");
        assertThat(export.path("feedback").get(0).path("rating").asText()).isEqualTo("UP");
        assertThat(export.path("dailyQuestions").get(0).path("questions").asInt()).isEqualTo(1);

        JsonNode deleted = delete(asha, HttpStatus.OK);
        assertThat(deleted.path("chats").asInt()).isEqualTo(1);
        assertThat(deleted.path("feedback").asInt()).isEqualTo(1);
        assertThat(delete(asha, HttpStatus.OK).path("chats").asInt())
                .as("deleting again is safe")
                .isZero();

        JsonNode after = export(asha, HttpStatus.OK);
        assertThat(after.path("chats")).isEmpty();
        assertThat(after.path("feedback")).isEmpty();
        assertThat(after.path("dailyQuestions")).isEmpty();
        assertThat(conversations.findById(ravisChat)).as("other people keep theirs").isPresent();
    }

    @Test
    void anotherServiceCannotUseIt() throws IOException {
        JwtMutator service =
                mockJwt()
                        .jwt(
                                jwt ->
                                        jwt.subject("upload-service")
                                                .claim("roles", List.of("SERVICE")));

        assertThat(export(service, HttpStatus.FORBIDDEN).path("code").asText())
                .isEqualTo("SIGN_IN_REQUIRED");
        delete(service, HttpStatus.FORBIDDEN);
    }

    @Test
    void aSignedOutCallIsTurnedAway() {
        client.get().uri(MY_DATA).exchange().expectStatus().isUnauthorized();
    }

    private JsonNode export(JwtMutator who, HttpStatus status) throws IOException {
        byte[] body =
                client.mutateWith(who)
                        .get()
                        .uri(MY_DATA)
                        .exchange()
                        .expectStatus()
                        .isEqualTo(status)
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(body);
    }

    private JsonNode delete(JwtMutator who, HttpStatus status) throws IOException {
        byte[] body =
                client.mutateWith(who)
                        .delete()
                        .uri(MY_DATA)
                        .exchange()
                        .expectStatus()
                        .isEqualTo(status)
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(body);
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

    private UUID ask(JwtMutator who, UUID chat, String question) throws IOException {
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.just(
                                QueryStreamEvent.token("Friday."),
                                QueryStreamEvent.sources(List.of()),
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

    private static JwtMutator as(String subject) {
        return mockJwt().jwt(jwt -> jwt.subject(subject));
    }
}
