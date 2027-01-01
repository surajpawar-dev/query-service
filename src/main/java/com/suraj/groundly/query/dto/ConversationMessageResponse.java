package com.suraj.groundly.query.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationMessageResponse(
        UUID id,
        String role,
        String content,
        List<SourceChunk> sources,
        Instant createdAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) FeedbackRating feedback,
        @JsonInclude(JsonInclude.Include.NON_NULL) Grounding grounding) {}
