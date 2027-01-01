package com.suraj.groundly.query.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Answers kept for repeat questions.
 *
 * @param enabled off answers every question afresh and keeps nothing
 * @param timeToLive how long an answer is given again before the question is answered afresh, so
 *     newly uploaded or deleted documents are picked up
 */
@Validated
@ConfigurationProperties(prefix = "app.query.saved-answers")
public record SavedAnswerProperties(boolean enabled, @NotNull Duration timeToLive) {}
