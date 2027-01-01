package com.suraj.groundly.query.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
import com.suraj.groundly.query.service.QueryOrchestrationService;
import com.suraj.groundly.query.support.PostgresSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.JwtMutator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class ConversationApiTest extends PostgresSupport {

    private static final String CHATS = "/api/v1/conversations";
    private static final String STREAM = "/api/v1/query/stream";
    private static final SourceChunk SOURCE =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    0,
                    "The fee is due on Friday.",
                    0.9,
                    Map.of());

    @Autowired private WebTestClient client;
    @MockitoBean private QueryOrchestrationService orchestration;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void aChatSavesEachQuestionAndAnswerAndSendsTheEarlierOnesNextTime() throws Exception {
        JwtMutator asha = as("asha");
        UUID chat = create(asha, null);
        answerWith("The fee is ", "due on Friday.");

        List<JsonNode> first = ask(asha, chat, "When is the fee due?");

        JsonNode done = first.get(first.size() - 1);
        assertThat(done.path("type").asText()).isEqualTo(QueryStreamEvent.TYPE_DONE);
        assertThat(done.path("conversationId").asText()).isEqualTo(chat.toString());
        assertThat(done.path("messageId").asText()).isNotBlank();

        answerWith("Pay it online.");
        ask(asha, chat, "How do I pay it?");

        ArgumentCaptor<QueryRequest> sent = ArgumentCaptor.forClass(QueryRequest.class);
        verify(orchestration, org.mockito.Mockito.times(2)).stream(sent.capture());
        assertThat(sent.getAllValues().get(0).history()).isEmpty();
        assertThat(sent.getAllValues().get(1).history())
                .extracting(m -> m.role() + ": " + m.content())
                .containsExactly(
                        "user: When is the fee due?", "assistant: The fee is due on Friday.");

        JsonNode saved = read(asha, chat);
        assertThat(saved.path("title").asText()).isEqualTo("When is the fee due?");
        assertThat(saved.path("messages")).hasSize(4);
        assertThat(saved.path("messages").get(1).path("sources").get(0).path("content").asText())
                .isEqualTo(SOURCE.content());
        assertThat(saved.path("messages").get(3).path("content").asText())
                .isEqualTo("Pay it online.");
    }

    @Test
    void chatsCanBeListedRenamedAndRemoved() throws Exception {
        JwtMutator ravi = as("ravi");
        UUID chat = create(ravi, "  Lease questions ");

        client.mutateWith(ravi)
                .get()
                .uri(CHATS)
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.totalElements")
                .isEqualTo(1)
                .jsonPath("$.content[0].title")
                .isEqualTo("Lease questions");

        client.mutateWith(ravi)
                .patch()
                .uri(CHATS + "/" + chat)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("title", "Renewal"))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.title")
                .isEqualTo("Renewal");

        client.mutateWith(ravi)
                .delete()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNoContent();
        client.mutateWith(ravi)
                .get()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNotFound()
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("CONVERSATION_NOT_FOUND");
    }

    @Test
    void nobodyElseCanSeeOrUseAChat() {
        UUID chat = create(as("meera"), null);
        JwtMutator other = as("someone-else");

        client.mutateWith(other)
                .get()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNotFound();
        client.mutateWith(other)
                .post()
                .uri(STREAM)
                .contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.TEXT_EVENT_STREAM)
                .bodyValue(Map.of("question", "What is in it?", "conversationId", chat))
                .exchange()
                .expectStatus()
                .isNotFound();
        client.mutateWith(other)
                .delete()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    @Test
    void aTitleMustHaveText() {
        UUID chat = create(as("kiran"), null);

        client.mutateWith(as("kiran"))
                .patch()
                .uri(CHATS + "/" + chat)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("title", " "))
                .exchange()
                .expectStatus()
                .isBadRequest();
    }

    @Test
    void chatsNeedAToken() {
        client.get().uri(CHATS).exchange().expectStatus().isUnauthorized();
    }

    @Test
    void searchFindsOnlyYourOwnChatsByTitleOrMessage() throws Exception {
        JwtMutator meera = as("search-meera-" + UUID.randomUUID());
        JwtMutator kabir = as("search-kabir-" + UUID.randomUUID());
        UUID feeChat = create(meera, null);
        answerWith("The late fee is 50 rupees and is due on Friday.");
        ask(meera, feeChat, "What is the late fee?");
        UUID leaseChat = create(meera, "Lease renewal notes");
        UUID otherChat = create(kabir, null);
        answerWith("Kabir's late fee answer.");
        ask(kabir, otherChat, "Late fee?");

        JsonNode byMessage = search(meera, "LATE   FEE");
        assertThat(byMessage).hasSize(1);
        assertThat(byMessage.get(0).path("id").asText()).isEqualTo(feeChat.toString());
        assertThat(byMessage.get(0).path("snippet").asText()).containsIgnoringCase("late fee");

        JsonNode byTitle = search(meera, "renewal");
        assertThat(byTitle).hasSize(1);
        assertThat(byTitle.get(0).path("id").asText()).isEqualTo(leaseChat.toString());
        assertThat(byTitle.get(0).path("snippet").isNull()).isTrue();

        assertThat(search(meera, "50%")).isEmpty();
        assertThat(search(meera, "_")).isEmpty();

        client.mutateWith(meera)
                .get()
                .uri(CHATS + "/search?q= ")
                .exchange()
                .expectStatus()
                .isBadRequest();
    }

    private JsonNode search(JwtMutator who, String words) throws Exception {
        byte[] body =
                client.mutateWith(who)
                        .get()
                        .uri(uri -> uri.path(CHATS + "/search").queryParam("q", words).build())
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(body);
    }

    private void answerWith(String... tokens) {
        Flux<QueryStreamEvent> events =
                Flux.concat(
                        Flux.fromArray(tokens).map(QueryStreamEvent::token),
                        Flux.just(
                                QueryStreamEvent.sources(List.of(SOURCE)),
                                QueryStreamEvent.done()));
        when(orchestration.stream(any())).thenReturn(events);
    }

    private UUID create(JwtMutator who, String title) {
        byte[] body =
                client.mutateWith(who)
                        .post()
                        .uri(CHATS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(title == null ? Map.of() : Map.of("title", title))
                        .exchange()
                        .expectStatus()
                        .isCreated()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        try {
            return UUID.fromString(mapper.readTree(body).path("id").asText());
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private List<JsonNode> ask(JwtMutator who, UUID chat, String question) throws Exception {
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
        java.util.ArrayList<JsonNode> events = new java.util.ArrayList<>();
        for (String line : data) {
            events.add(mapper.readTree(line));
        }
        return events;
    }

    private JsonNode read(JwtMutator who, UUID chat) throws Exception {
        byte[] body =
                client.mutateWith(who)
                        .get()
                        .uri(CHATS + "/" + chat)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(body);
    }

    private static JwtMutator as(String subject) {
        return mockJwt().jwt(jwt -> jwt.subject(subject));
    }
}
