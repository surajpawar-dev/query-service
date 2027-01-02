package com.suraj.groundly.query.slack;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.conversation.ConversationalQueryService;
import com.suraj.groundly.query.dto.Grounding;
import com.suraj.groundly.query.dto.GroundingLevel;
import com.suraj.groundly.query.dto.QueryRequest;
import com.suraj.groundly.query.dto.QueryStreamEvent;
import com.suraj.groundly.query.support.PostgresSupport;
import com.suraj.groundly.query.support.StubServer;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@SpringBootTest(
        properties = {
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test",
            "app.slack.enabled=true",
            "app.slack.signing-secret=" + SlackSignatureVerifierTest.SECRET,
            "app.slack.bot-token=xoxb-test-token",
            "app.slack.groundly-api-key=gk_slack_key",
            "app.slack.app-url=https://groundly.example"
        })
@AutoConfigureWebTestClient
class SlackApiTest extends PostgresSupport {

    private static final String COMMANDS = "/api/v1/slack/commands";
    private static final String EVENTS = "/api/v1/slack/events";
    private static final String KEY_EXCHANGE = "/api/v1/auth/api-keys/token";
    private static final String POST_MESSAGE = "/api/chat.postMessage";
    private static final String HOOK = "/hooks/commands/T1/42/abc";

    private static final StubServer STUB = new StubServer();

    @DynamicPropertySource
    static void slack(DynamicPropertyRegistry registry) {
        registry.add("app.slack.auth-base-url", STUB::url);
        registry.add("app.slack.api-base-url", () -> STUB.url() + "/api");
        registry.add("app.slack.response-url-prefix", () -> STUB.url() + "/hooks/");
    }

    @AfterAll
    static void stop() {
        STUB.close();
    }

    @Autowired private WebTestClient client;
    @Autowired private SlackSignatureVerifier signatures;
    @Autowired private GroundlyAccount account;
    @MockitoBean private ConversationalQueryService queries;
    @MockitoBean private ReactiveJwtDecoder decoder;
    private final ObjectMapper mapper = new ObjectMapper();

    @BeforeEach
    void stubs() {
        STUB.reset();
        account.forget();
        clearInvocations(queries);
        STUB.reply(
                KEY_EXCHANGE,
                200,
                "application/json",
                "{\"accessToken\":\"slack-access\",\"tokenType\":\"Bearer\",\"expiresIn\":900}");
        STUB.reply(POST_MESSAGE, 200, "application/json", "{\"ok\":true,\"ts\":\"1.2\"}");
        STUB.reply(HOOK, 200, "text/plain", "ok");
        when(decoder.decode(anyString()))
                .thenAnswer(
                        asked ->
                                Mono.just(
                                        Jwt.withTokenValue(asked.getArgument(0))
                                                .header("alg", "RS256")
                                                .subject("slack-bot")
                                                .claim("roles", List.of("USER"))
                                                .issuedAt(Instant.now())
                                                .expiresAt(Instant.now().plusSeconds(900))
                                                .build()));
        when(queries.stream(any(QueryRequest.class)))
                .thenAnswer(
                        asked ->
                                ReactiveSecurityContextHolder.getContext()
                                        .map(context -> context.getAuthentication().getName())
                                        .defaultIfEmpty("nobody")
                                        .flatMapMany(
                                                who ->
                                                        Flux.just(
                                                                QueryStreamEvent.sources(
                                                                        List.of(
                                                                                SlackMessagesTest
                                                                                        .HANDBOOK)),
                                                                QueryStreamEvent.token(
                                                                        "You get **24 days** "),
                                                                QueryStreamEvent.token(
                                                                        "of leave [1]. Asked as "
                                                                                + who
                                                                                + "."),
                                                                QueryStreamEvent.done(
                                                                        new Grounding(
                                                                                92,
                                                                                GroundingLevel
                                                                                        .STRONG,
                                                                                2,
                                                                                2,
                                                                                List.of())))));
    }

    @Test
    void refusesRequestsThatSlackDidntSign() {
        client.post()
                .uri(COMMANDS)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .header(SlackSignatureVerifier.TIMESTAMP_HEADER, now())
                .header(SlackSignatureVerifier.SIGNATURE_HEADER, "v0=" + "0".repeat(64))
                .bodyValue("text=leave")
                .exchange()
                .expectStatus()
                .isUnauthorized();
        client.post()
                .uri(EVENTS)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"type\":\"url_verification\",\"challenge\":\"c\"}")
                .exchange()
                .expectStatus()
                .isUnauthorized();
        verify(queries, never()).stream(any());
    }

    @Test
    void answersTheAddressCheckWhenTheAppIsSetUp() throws IOException {
        JsonNode reply =
                event(
                        "{\"type\":\"url_verification\",\"challenge\":\"3eZbrw1aBm2rZgRNFdxV2595E9CY3gmdALWMmHkvFXO7tYXAYM8P\"}",
                        null);
        assertThat(reply.path("challenge").asText())
                .isEqualTo("3eZbrw1aBm2rZgRNFdxV2595E9CY3gmdALWMmHkvFXO7tYXAYM8P");
    }

    @Test
    void aSlashCommandIsAcknowledgedAndThenAnsweredWithCitationsAndGrounding() throws IOException {
        JsonNode ack =
                command(
                        "command=%2Fgroundly&text=How+many+leave+days%3F&response_url="
                                + encode(STUB.url() + HOOK));
        assertThat(ack.path("text").asText()).isEqualTo(SlackMessages.WORKING);
        assertThat(ack.path("response_type").asText()).isEqualTo("ephemeral");

        JsonNode answer = mapper.readTree(waitFor(() -> STUB.calls(HOOK)).get(0).body());
        assertThat(answer.path("response_type").asText()).isEqualTo("in_channel");
        String blocks = answer.path("blocks").toString();
        assertThat(blocks)
                .contains("\"> How many leave days?\"")
                .contains("You get *24 days* of leave [1]. Asked as slack-bot.")
                .contains("*[1]* handbook.pdf, page 15")
                .contains("Backed by your documents")
                .contains("92/100")
                .contains("Open Groundly");

        ArgumentCaptor<QueryRequest> asked = ArgumentCaptor.forClass(QueryRequest.class);
        verify(queries).stream(asked.capture());
        assertThat(asked.getValue().question()).isEqualTo("How many leave days?");
        assertThat(asked.getValue().includeSources()).isTrue();
        assertThat(STUB.calls(KEY_EXCHANGE).get(0).body()).contains("gk_slack_key");
    }

    @Test
    void anEmptyCommandGetsHelpAndASlackCertificateCheckGetsAnOk() throws IOException {
        assertThat(command("command=%2Fgroundly&text=+").path("text").asText())
                .isEqualTo(SlackMessages.HELP);
        assertThat(command("ssl_check=1&token=x").isEmpty()).isTrue();
        verify(queries, never()).stream(any());
    }

    @Test
    void aReplyAddressThatIsntSlacksIsNeverCalled() throws IOException, InterruptedException {
        command("text=leave&response_url=" + encode("https://attacker.example/collect"));
        verify(queries, timeout(5000)).stream(any());
        Thread.sleep(300);
        assertThat(STUB.calls(HOOK)).isEmpty();
    }

    @Test
    void aMentionIsAnsweredInItsThreadWithTheBotToken() throws IOException {
        event(mention("Ev1", "<@U0APP> how many leave days?", "1700000000.000100", null), null);

        StubServer.Call posted = waitFor(() -> STUB.calls(POST_MESSAGE)).get(0);
        assertThat(posted.header("Authorization")).isEqualTo("Bearer xoxb-test-token");
        JsonNode body = mapper.readTree(posted.body());
        assertThat(body.path("channel").asText()).isEqualTo("C123");
        assertThat(body.path("thread_ts").asText()).isEqualTo("1700000000.000100");
        assertThat(body.path("blocks").toString())
                .contains("Asked as slack-bot")
                .doesNotContain("&gt; how many");

        ArgumentCaptor<QueryRequest> asked = ArgumentCaptor.forClass(QueryRequest.class);
        verify(queries).stream(asked.capture());
        assertThat(asked.getValue().question()).isEqualTo("how many leave days?");
    }

    @Test
    void aMentionInsideAThreadIsAnsweredInThatThread() throws IOException {
        event(
                mention("Ev2", "<@U0APP> and sick days?", "1700000000.000200", "1700000000.000100"),
                null);
        JsonNode body = mapper.readTree(waitFor(() -> STUB.calls(POST_MESSAGE)).get(0).body());
        assertThat(body.path("thread_ts").asText()).isEqualTo("1700000000.000100");
    }

    @Test
    void retriesBotMessagesAndRepeatsAreNotAnsweredAgain()
            throws IOException, InterruptedException {
        event(mention("Ev3", "<@U0APP> refund window?", "1.1", null), null);
        waitFor(() -> STUB.calls(POST_MESSAGE));
        event(mention("Ev3", "<@U0APP> refund window?", "1.1", null), null);
        event(mention("Ev4", "<@U0APP> refund window?", "1.1", null), "1");
        event(
                "{\"type\":\"event_callback\",\"event_id\":\"Ev5\",\"event\":{\"type\":\"app_mention\",\"bot_id\":\"B1\",\"channel\":\"C123\",\"ts\":\"1.3\",\"text\":\"<@U0APP> hi\"}}",
                null);
        Thread.sleep(500);
        verify(queries, timeout(1000).times(1)).stream(any());
        assertThat(STUB.calls(POST_MESSAGE)).hasSize(1);
    }

    @Test
    void theAccessTokenIsKeptBetweenQuestions() throws IOException {
        // Both arrive before the first sign-in is done, and share it.
        event(mention("Ev6", "<@U0APP> one", "2.1", null), null);
        event(mention("Ev7", "<@U0APP> two", "2.2", null), null);
        waitFor(() -> STUB.calls(POST_MESSAGE).size() >= 2 ? STUB.calls(POST_MESSAGE) : List.of());
        assertThat(STUB.calls(KEY_EXCHANGE)).hasSize(1);
    }

    @Test
    void aMentionWithNoQuestionGetsHelp() throws IOException {
        event(mention("Ev8", "<@U0APP>", "3.1", null), null);
        JsonNode body = mapper.readTree(waitFor(() -> STUB.calls(POST_MESSAGE)).get(0).body());
        assertThat(body.path("text").asText()).isEqualTo(SlackResponder.MENTION_HELP);
        verify(queries, never()).stream(any());
    }

    @Test
    void aFailedAnswerIsToldPlainlyWithoutItsDetails() throws IOException {
        when(queries.stream(any(QueryRequest.class)))
                .thenReturn(Flux.error(new IllegalStateException("jdbc password=hunter2")));
        event(mention("Ev9", "<@U0APP> anything", "4.1", null), null);
        JsonNode body = mapper.readTree(waitFor(() -> STUB.calls(POST_MESSAGE)).get(0).body());
        assertThat(body.path("text").asText()).isEqualTo(SlackMessages.FAILED);
        assertThat(body.toString()).doesNotContain("hunter2");
    }

    private JsonNode command(String body) throws IOException {
        String timestamp = now();
        byte[] reply =
                client.post()
                        .uri(COMMANDS)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .header(SlackSignatureVerifier.TIMESTAMP_HEADER, timestamp)
                        .header(
                                SlackSignatureVerifier.SIGNATURE_HEADER,
                                signatures.sign(timestamp, body))
                        .bodyValue(body)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(reply);
    }

    private JsonNode event(String body, String retry) throws IOException {
        String timestamp = now();
        byte[] reply =
                client.post()
                        .uri(EVENTS)
                        .contentType(MediaType.APPLICATION_JSON)
                        .header(SlackSignatureVerifier.TIMESTAMP_HEADER, timestamp)
                        .header(
                                SlackSignatureVerifier.SIGNATURE_HEADER,
                                signatures.sign(timestamp, body))
                        .headers(
                                headers -> {
                                    if (retry != null) {
                                        headers.add(SlackController.RETRY_HEADER, retry);
                                    }
                                })
                        .bodyValue(body)
                        .exchange()
                        .expectStatus()
                        .isOk()
                        .expectBody()
                        .returnResult()
                        .getResponseBody();
        return mapper.readTree(reply);
    }

    private String mention(String eventId, String text, String ts, String threadTs)
            throws IOException {
        var event =
                mapper.createObjectNode()
                        .put("type", "app_mention")
                        .put("channel", "C123")
                        .put("user", "U9")
                        .put("ts", ts)
                        .put("text", text);
        if (threadTs != null) {
            event.put("thread_ts", threadTs);
        }
        var payload =
                mapper.createObjectNode().put("type", "event_callback").put("event_id", eventId);
        payload.set("event", event);
        return mapper.writeValueAsString(payload);
    }

    private static String now() {
        return String.valueOf(Instant.now().getEpochSecond());
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static <T> List<T> waitFor(Supplier<List<T>> calls) {
        long until = System.currentTimeMillis() + 10_000;
        while (System.currentTimeMillis() < until) {
            List<T> found = calls.get();
            if (!found.isEmpty()) {
                return found;
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        throw new AssertionError("Slack was never called");
    }
}
