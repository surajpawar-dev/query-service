package com.suraj.groundly.query.slack;

import com.fasterxml.jackson.databind.JsonNode;
import com.suraj.groundly.query.config.SlackProperties;
import com.suraj.groundly.query.platform.aop.Monitored;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * Sends messages to Slack over plain HTTP: a slash command's reply to the address Slack gave with
 * the command, and answers to mentions through the Web API with the bot token.
 */
@Monitored
@Component
@ConditionalOnProperty(prefix = "app.slack", name = "enabled", havingValue = "true")
public class SlackClient {

    static final String POST_MESSAGE = "/chat.postMessage";
    private static final String CHANNEL = "channel";
    private static final String THREAD_TS = "thread_ts";
    private static final String OK = "ok";
    private static final String ERROR = "error";
    private static final String UNKNOWN_ERROR = "unknown_error";
    private static final Duration SEND_TIMEOUT = Duration.ofSeconds(15);

    private final WebClient http;
    private final WebClient api;
    private final String responseUrlPrefix;
    private final boolean hasBotToken;

    public SlackClient(SlackProperties properties, WebClient.Builder webClientBuilder) {
        this.http = webClientBuilder.clone().build();
        WebClient.Builder apiBuilder = webClientBuilder.clone().baseUrl(properties.apiBaseUrl());
        if (properties.hasBotToken()) {
            apiBuilder.defaultHeaders(
                    headers -> headers.setBearerAuth(properties.botToken().trim()));
        }
        this.api = apiBuilder.build();
        this.responseUrlPrefix = properties.responseUrlPrefix();
        this.hasBotToken = properties.hasBotToken();
    }

    /** Replies to a slash command at the address Slack gave with it. */
    public Mono<Void> reply(String responseUrl, Map<String, Object> message) {
        if (responseUrl == null || !responseUrl.startsWith(responseUrlPrefix)) {
            // The address comes from a signed request, but only Slack's own is ever called.
            return Mono.error(new IllegalArgumentException("Not a Slack reply address"));
        }
        return http.post()
                .uri(responseUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(message)
                .retrieve()
                .toBodilessEntity()
                .timeout(SEND_TIMEOUT)
                .then();
    }

    /** Posts a message to a channel, in a thread when {@code threadTs} is given. */
    public Mono<Void> post(String channel, String threadTs, Map<String, Object> message) {
        if (!hasBotToken) {
            return Mono.error(
                    new SlackSetupException(
                            "Set SLACK_BOT_TOKEN to the app's bot token to answer mentions"));
        }
        Map<String, Object> body = new LinkedHashMap<>(message);
        body.put(CHANNEL, channel);
        if (threadTs != null && !threadTs.isBlank()) {
            body.put(THREAD_TS, threadTs);
        }
        return api.post()
                .uri(POST_MESSAGE)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .timeout(SEND_TIMEOUT)
                .flatMap(
                        reply ->
                                reply.path(OK).asBoolean(false)
                                        ? Mono.<Void>empty()
                                        : Mono.error(
                                                new SlackApiException(
                                                        reply.path(ERROR).asText(UNKNOWN_ERROR))));
    }

    /** Slack's Web API said no, with its own error code such as {@code not_in_channel}. */
    public static final class SlackApiException extends RuntimeException {

        public SlackApiException(String error) {
            super("Slack refused the message: " + error);
        }
    }
}
