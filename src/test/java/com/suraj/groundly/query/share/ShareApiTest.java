package com.suraj.groundly.query.share;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.dto.SourceChunk;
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
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.JwtMutator;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import reactor.core.publisher.Flux;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class ShareApiTest extends PostgresSupport {

    private static final String CHATS = "/api/v1/conversations";
    private static final String SHARES = "/api/v1/shares";
    private static final String SHARED = "/api/v1/shared/";
    private static final SourceChunk SOURCE =
            new SourceChunk(
                    UUID.randomUUID(),
                    UUID.randomUUID(),
                    0,
                    "The fee is due on Friday.",
                    0.9,
                    Map.of("source", "private/asha/lease.pdf", "pageNumber", 2, "citation", 1));

    @Autowired private WebTestClient client;
    @Autowired private CorsConfigurationSource cors;
    @MockitoBean private QueryOrchestrationService orchestration;
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void aLinkShowsTheChatAsItWasSharedAndLaterMessagesStayPrivate() {
        JwtMutator asha = as("asha");
        UUID chat = create(asha, "Lease questions");
        ask(asha, chat, "When is the fee due?");

        JsonNode link = share(asha, chat, "ANYONE");
        String token = link.path("token").asText();
        assertThat(link.path("sharedMessages").asInt()).isEqualTo(2);

        JsonNode view = json(client.get().uri(SHARED + token).exchange(), HttpStatus.OK);
        assertThat(view.path("title").asText()).isEqualTo("Lease questions");
        assertThat(view.path("messages")).hasSize(2);
        JsonNode source = view.path("messages").get(1).path("sources").get(0);
        assertThat(source.path("content").asText()).isEqualTo("The fee is due on Friday.");
        assertThat(source.path("metadata").path("source").asText()).isEqualTo("lease.pdf");
        assertThat(source.path("documentId").asText()).isNotEqualTo(SOURCE.documentId().toString());
        assertThat(view.toString()).doesNotContain("asha-").doesNotContain("private/");

        ask(asha, chat, "Can I pay late?");
        assertThat(
                        json(client.get().uri(SHARED + token).exchange(), HttpStatus.OK)
                                .path("messages"))
                .hasSize(2);
        JsonNode behind =
                json(
                        client.mutateWith(asha).get().uri(CHATS + "/" + chat + "/share").exchange(),
                        HttpStatus.OK);
        assertThat(behind.path("chatMessages").asInt()).isEqualTo(4);

        JsonNode updated = share(asha, chat, "ANYONE");
        assertThat(updated.path("token").asText()).as("updating keeps the link").isEqualTo(token);
        assertThat(
                        json(client.get().uri(SHARED + token).exchange(), HttpStatus.OK)
                                .path("messages"))
                .hasSize(4);
    }

    @Test
    void aSignedInOnlyLinkNeedsASignIn() {
        JwtMutator asha = as("asha");
        UUID chat = create(asha, null);
        ask(asha, chat, "When is the fee due?");
        String token = share(asha, chat, "SIGNED_IN").path("token").asText();

        client.get().uri(SHARED + token).exchange().expectStatus().isUnauthorized();
        client.mutateWith(as("ravi")).get().uri(SHARED + token).exchange().expectStatus().isOk();
    }

    @Test
    void continuingCopiesTheChatIntoTheViewersOwnChats() {
        JwtMutator asha = as("asha");
        JwtMutator ravi = as("ravi");
        UUID chat = create(asha, "Lease questions");
        ask(asha, chat, "When is the fee due?");
        String token = share(asha, chat, "ANYONE").path("token").asText();

        client.post().uri(SHARED + token + "/continue").exchange().expectStatus().isUnauthorized();
        JsonNode copy =
                json(
                        client.mutateWith(ravi).post().uri(SHARED + token + "/continue").exchange(),
                        HttpStatus.CREATED);

        JsonNode own =
                json(
                        client.mutateWith(ravi)
                                .get()
                                .uri(CHATS + "/" + copy.path("id").asText())
                                .exchange(),
                        HttpStatus.OK);
        assertThat(own.path("title").asText()).isEqualTo("Lease questions");
        assertThat(own.path("messages")).hasSize(2);
        client.mutateWith(ravi)
                .get()
                .uri(CHATS + "/" + chat)
                .exchange()
                .expectStatus()
                .isNotFound();
    }

    @Test
    void onlyTheOwnerCanListChangeOrRemoveALink() {
        JwtMutator asha = as("asha");
        JwtMutator ravi = as("ravi");
        UUID chat = create(asha, null);
        ask(asha, chat, "When is the fee due?");
        String token = share(asha, chat, "ANYONE").path("token").asText();

        assertThat(json(client.mutateWith(ravi).get().uri(SHARES).exchange(), HttpStatus.OK))
                .isEmpty();
        client.mutateWith(ravi)
                .delete()
                .uri(SHARES + "/" + token)
                .exchange()
                .expectStatus()
                .isNotFound();
        client.mutateWith(ravi)
                .post()
                .uri(CHATS + "/" + chat + "/share")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("audience", "ANYONE"))
                .exchange()
                .expectStatus()
                .isNotFound();

        JsonNode changed =
                json(
                        client.mutateWith(asha)
                                .patch()
                                .uri(SHARES + "/" + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .bodyValue(Map.of("audience", "SIGNED_IN"))
                                .exchange(),
                        HttpStatus.OK);
        assertThat(changed.path("audience").asText()).isEqualTo("SIGNED_IN");
        assertThat(json(client.mutateWith(asha).get().uri(SHARES).exchange(), HttpStatus.OK))
                .hasSize(1);

        client.mutateWith(asha)
                .delete()
                .uri(SHARES + "/" + token)
                .exchange()
                .expectStatus()
                .isNoContent();
        client.get().uri(SHARED + token).exchange().expectStatus().isNotFound();
    }

    @Test
    void theAppCanChangeAndRemoveLinksFromTheBrowser() {
        CorsConfiguration rules =
                cors.getCorsConfiguration(
                        MockServerWebExchange.from(MockServerHttpRequest.options(SHARES + "/any")));

        assertThat(rules).isNotNull();
        assertThat(rules.getAllowedMethods()).contains("PATCH", "DELETE");
    }

    @Test
    void anEmptyChatCannotBeShared() {
        JwtMutator asha = as("asha");
        UUID chat = create(asha, null);

        client.mutateWith(asha)
                .post()
                .uri(CHATS + "/" + chat + "/share")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(Map.of("audience", "ANYONE"))
                .exchange()
                .expectStatus()
                .isBadRequest();
    }

    private JsonNode share(JwtMutator who, UUID chat, String audience) {
        return json(
                client.mutateWith(who)
                        .post()
                        .uri(CHATS + "/" + chat + "/share")
                        .contentType(MediaType.APPLICATION_JSON)
                        .bodyValue(Map.of("audience", audience))
                        .exchange(),
                HttpStatus.OK);
    }

    private UUID create(JwtMutator who, String title) {
        JsonNode created =
                json(
                        client.mutateWith(who)
                                .post()
                                .uri(CHATS)
                                .contentType(MediaType.APPLICATION_JSON)
                                .bodyValue(title == null ? Map.of() : Map.of("title", title))
                                .exchange(),
                        HttpStatus.CREATED);
        return UUID.fromString(created.path("id").asText());
    }

    private void ask(JwtMutator who, UUID chat, String question) {
        when(orchestration.stream(any()))
                .thenReturn(
                        Flux.just(
                                QueryStreamEvent.token("The fee is due on Friday."),
                                QueryStreamEvent.sources(List.of(SOURCE)),
                                QueryStreamEvent.done()));
        client.mutateWith(who)
                .post()
                .uri("/api/v1/query/stream")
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
    }

    private JsonNode json(WebTestClient.ResponseSpec response, HttpStatus status) {
        byte[] body =
                response.expectStatus()
                        .isEqualTo(status)
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        try {
            return mapper.readTree(body);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Each test has its own people, since every test class shares one database. */
    private static JwtMutator as(String name) {
        String subject = name + "-" + UUID.randomUUID();
        return mockJwt().jwt(jwt -> jwt.subject(subject));
    }
}
