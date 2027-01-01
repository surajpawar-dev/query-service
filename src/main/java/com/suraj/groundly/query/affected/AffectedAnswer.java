package com.suraj.groundly.query.affected;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.UUID;

/**
 * An answer built from a document that has since changed.
 *
 * @param kind {@code CHAT} for an answer in a saved chat, {@code SAVED} for an answer kept to give
 *     again when the same question is asked
 * @param conversationId the chat, for {@code CHAT}
 * @param title the chat's title, for {@code CHAT}
 * @param usedChangedPart whether a passage the answer used holds a sentence that changed
 * @param changedSentence the first changed sentence found in those passages
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AffectedAnswer(
        String kind,
        UUID conversationId,
        UUID messageId,
        String title,
        String question,
        String answer,
        Instant answeredAt,
        boolean usedChangedPart,
        String changedSentence) {

    public static final String CHAT = "CHAT";
    public static final String SAVED = "SAVED";
}
