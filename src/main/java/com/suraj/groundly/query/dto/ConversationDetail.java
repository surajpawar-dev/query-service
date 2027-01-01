package com.suraj.groundly.query.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** A saved chat with all its messages, oldest first. */
public record ConversationDetail(
        UUID id,
        String title,
        Instant createdAt,
        Instant updatedAt,
        List<ConversationMessageResponse> messages) {}
