package com.suraj.groundly.query.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Watched questions.
 *
 * @param maxPerPerson how many questions one person may watch
 * @param recheckAfter how long after a check a question is looked at again, unless asked to now
 */
@Validated
@ConfigurationProperties(prefix = "app.query.watches")
public record AnswerWatchProperties(@Min(1) int maxPerPerson, @NotNull Duration recheckAfter) {}
