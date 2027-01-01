package com.suraj.groundly.query.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * A chat's share link, as its owner sees it.
 *
 * @param token the part of the link after {@code /share/}
 * @param conversationId the chat it was made from
 * @param title the chat's title when it was shared
 * @param audience who can open it
 * @param sharedMessages messages the link shows
 * @param chatMessages messages the chat has now; more than {@code sharedMessages} means the link is
 *     behind and can be updated
 * @param createdAt when the link was made
 * @param updatedAt when the link's copy was last taken
 */
public record ShareLinkResponse(
        String token,
        UUID conversationId,
        String title,
        ShareAudience audience,
        int sharedMessages,
        int chatMessages,
        Instant createdAt,
        Instant updatedAt) {}
