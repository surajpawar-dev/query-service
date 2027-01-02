package com.suraj.groundly.query.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * The Slack app: a slash command and mentions of the app answered from one Groundly account's
 * documents. Off by default.
 *
 * @param enabled whether the Slack endpoints are turned on
 * @param signingSecret the app's signing secret, used to check that each request came from Slack
 * @param botToken the app's bot token ({@code xoxb-...}), used to answer mentions
 * @param groundlyApiKey a personal API key of the Groundly account whose documents the app answers
 *     from; needed when login is on
 * @param authBaseUrl where the auth service is, to swap the API key for an access token
 * @param apiBaseUrl Slack's Web API
 * @param responseUrlPrefix the only address a slash command's reply may be sent to
 * @param maxRequestAge how old a signed request may be, against replayed requests
 * @param answerTimeout how long one answer may take
 * @param maxConcurrentAnswers answers worked on at once; more are turned away with a busy note
 * @param topK passages searched for each question
 * @param commandAnswersInChannel whether a slash command's answer is shown to the whole channel
 *     rather than only to the person who asked
 * @param appUrl the address people open Groundly at, linked under each answer when set
 */
@Validated
@ConfigurationProperties(prefix = "app.slack")
public record SlackProperties(
        boolean enabled,
        String signingSecret,
        String botToken,
        String groundlyApiKey,
        @NotNull String authBaseUrl,
        @NotNull String apiBaseUrl,
        @NotNull String responseUrlPrefix,
        @NotNull Duration maxRequestAge,
        @NotNull Duration answerTimeout,
        @Min(1) int maxConcurrentAnswers,
        @Min(1) @Max(50) int topK,
        boolean commandAnswersInChannel,
        String appUrl) {

    public boolean hasBotToken() {
        return botToken != null && !botToken.isBlank();
    }

    public boolean hasAppUrl() {
        return appUrl != null && !appUrl.isBlank();
    }
}
