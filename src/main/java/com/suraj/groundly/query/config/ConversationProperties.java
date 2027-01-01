package com.suraj.groundly.query.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Saved chats.
 *
 * @param historySize how many earlier messages go with a new question
 * @param databaseThreads threads that run database calls, off the event loop
 * @param databaseQueueSize calls that may wait for one of those threads
 */
@Validated
@ConfigurationProperties(prefix = "app.conversations")
public record ConversationProperties(
        @Min(0) @Max(12) int historySize,
        @Min(1) int databaseThreads,
        @Min(1) int databaseQueueSize) {}
