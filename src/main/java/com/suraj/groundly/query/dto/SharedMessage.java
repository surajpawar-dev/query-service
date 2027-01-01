package com.suraj.groundly.query.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * A question or an answer in a shared chat. Sources carry only the quoted passage, the file name
 * and the page; their ids are replaced so they lead nowhere.
 */
public record SharedMessage(
        String role,
        String content,
        List<SourceChunk> sources,
        Instant createdAt,
        @JsonInclude(JsonInclude.Include.NON_NULL) Grounding grounding) {}
