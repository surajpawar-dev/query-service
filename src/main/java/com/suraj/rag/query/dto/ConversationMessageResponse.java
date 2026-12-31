package com.suraj.rag.query.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ConversationMessageResponse(
        UUID id, String role, String content, List<SourceChunk> sources, Instant createdAt) {}
