package com.suraj.groundly.query.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A saved rating, with the question, answer and sources it was given for. */
public record AnswerFeedbackResponse(
        UUID messageId,
        UUID conversationId,
        FeedbackRating rating,
        String comment,
        String question,
        String answer,
        List<SourceChunk> sources,
        Double topScore,
        Instant createdAt,
        Instant updatedAt) {}
