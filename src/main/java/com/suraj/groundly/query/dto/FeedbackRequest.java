package com.suraj.groundly.query.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** A rating for an answer, with an optional note on what was wrong or right. */
public record FeedbackRequest(
        @NotNull FeedbackRating rating, @Size(max = FeedbackRequest.MAX_COMMENT) String comment) {

    public static final int MAX_COMMENT = 1000;
}
