package com.suraj.groundly.query.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Rewriting a follow-up question into a full question before the search.
 *
 * @param enabled off sends the earlier messages and the question to the search as they are
 * @param timeout how long to wait for the model before searching with the question as asked
 * @param historyMessages how many of the latest earlier messages the model sees
 * @param translateForSearch on adds an English translation to the search for a question that is not
 *     written in the Latin alphabet, so it also finds passages in English documents
 */
@Validated
@ConfigurationProperties(prefix = "app.query.rewrite")
public record QuestionRewriteProperties(
        boolean enabled,
        @NotNull Duration timeout,
        @Min(1) @Max(12) int historyMessages,
        boolean translateForSearch) {}
