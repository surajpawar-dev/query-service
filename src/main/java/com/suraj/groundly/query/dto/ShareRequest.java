package com.suraj.groundly.query.dto;

import jakarta.validation.constraints.NotNull;

/**
 * Shares a chat as it is now, or updates its link to include the newest messages.
 *
 * @param audience who can open the link
 */
public record ShareRequest(@NotNull ShareAudience audience) {}
