package com.suraj.groundly.query.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * A saved chat that matches a search. {@code snippet} is the part of the newest matching message
 * around the match, or null when only the title matched; {@code role} says who wrote that message.
 */
public record ConversationSearchHit(
        UUID id, String title, Instant updatedAt, String snippet, String role) {}
