package com.suraj.groundly.query.slack;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

/**
 * Where Slack sends the app's slash command and its events. Every request must carry Slack's
 * signature, checked against the raw body before anything in it is read.
 */
@RestController
@RequestMapping(ApiPaths.SLACK)
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class SlackController {

    static final String RETRY_HEADER = "X-Slack-Retry-Num";

    private static final String TYPE = "type";
    private static final String URL_VERIFICATION = "url_verification";
    private static final String EVENT_CALLBACK = "event_callback";
    private static final String APP_MENTION = "app_mention";
    private static final String CHALLENGE = "challenge";
    private static final String EVENT = "event";
    private static final String EVENT_ID = "event_id";
    private static final String BOT_ID = "bot_id";
    private static final String SUBTYPE = "subtype";
    private static final String CHANNEL = "channel";
    private static final String TS = "ts";
    private static final String THREAD_TS = "thread_ts";
    private static final String TEXT = "text";
    private static final String RESPONSE_URL = "response_url";
    private static final String SSL_CHECK = "ssl_check";

    private final SlackSignatureVerifier signatures;
    private final SlackResponder responder;
    private final ObjectMapper objectMapper;

    public SlackController(
            SlackSignatureVerifier signatures,
            SlackResponder responder,
            ObjectMapper objectMapper) {
        this.signatures = signatures;
        this.responder = responder;
        this.objectMapper = objectMapper;
    }

    /**
     * A slash command, sent as a form. The body is read as it came, because the signature covers
     * those exact bytes. The answer follows at the command's reply address.
     */
    @PostMapping(
            value = ApiPaths.SLACK_COMMANDS,
            consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Mono<Map<String, Object>> command(ServerHttpRequest request) {
        return rawBody(request)
                .map(
                        body -> {
                            HttpHeaders headers = request.getHeaders();
                            verify(
                                    headers.getFirst(SlackSignatureVerifier.TIMESTAMP_HEADER),
                                    headers.getFirst(SlackSignatureVerifier.SIGNATURE_HEADER),
                                    body);
                            Map<String, String> form = SlackText.form(body);
                            if (form.containsKey(SSL_CHECK)) {
                                // Slack checks the certificate now and then; it needs only a 200.
                                return Map.<String, Object>of();
                            }
                            return responder.command(
                                    new SlackResponder.SlashCommand(
                                            form.get(TEXT), form.get(RESPONSE_URL)));
                        });
    }

    /** An event: the address check when the app is set up, then mentions of the app. */
    @PostMapping(
            value = ApiPaths.SLACK_EVENTS,
            consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> event(
            @RequestHeader(value = SlackSignatureVerifier.TIMESTAMP_HEADER, required = false)
                    String timestamp,
            @RequestHeader(value = SlackSignatureVerifier.SIGNATURE_HEADER, required = false)
                    String signature,
            @RequestHeader(value = RETRY_HEADER, required = false) String retry,
            @RequestBody(required = false) String body) {
        verify(timestamp, signature, body);
        JsonNode payload = read(body);
        String type = payload.path(TYPE).asText();
        if (URL_VERIFICATION.equals(type)) {
            return Map.of(CHALLENGE, payload.path(CHALLENGE).asText());
        }
        JsonNode event = payload.path(EVENT);
        // A retry means Slack didn't see the first reply in time; the first delivery is answered.
        if (EVENT_CALLBACK.equals(type) && retry == null && isMention(event)) {
            responder.mention(
                    new SlackResponder.Mention(
                            payload.path(EVENT_ID).asText(null),
                            event.path(CHANNEL).asText(),
                            event.path(TS).asText(null),
                            event.path(THREAD_TS).asText(null),
                            event.path(TEXT).asText("")));
        }
        return Map.of();
    }

    /** A person's mention of the app; never a message from a bot, the app's own included. */
    private static boolean isMention(JsonNode event) {
        return APP_MENTION.equals(event.path(TYPE).asText())
                && !event.hasNonNull(BOT_ID)
                && !event.hasNonNull(SUBTYPE)
                && !event.path(CHANNEL).asText().isEmpty();
    }

    private void verify(String timestamp, String signature, String body) {
        if (!signatures.isValid(timestamp, signature, body)) {
            throw new QueryException(ErrorCode.SLACK_SIGNATURE_INVALID);
        }
    }

    private static Mono<String> rawBody(ServerHttpRequest request) {
        return DataBufferUtils.join(request.getBody())
                .map(
                        buffer -> {
                            try {
                                return buffer.toString(StandardCharsets.UTF_8);
                            } finally {
                                DataBufferUtils.release(buffer);
                            }
                        })
                .defaultIfEmpty("");
    }

    private JsonNode read(String body) {
        try {
            return objectMapper.readTree(body);
        } catch (JsonProcessingException unreadable) {
            throw new QueryException(ErrorCode.SLACK_REQUEST_INVALID);
        }
    }
}
