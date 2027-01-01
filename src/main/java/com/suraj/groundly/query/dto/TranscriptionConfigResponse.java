package com.suraj.groundly.query.dto;

/**
 * Whether the server can turn speech into text, and the limits of one recording.
 *
 * @param enabled whether {@code POST /api/v1/transcriptions} is available
 * @param maxSeconds the longest recording accepted
 * @param maxBytes the largest recording accepted
 */
public record TranscriptionConfigResponse(boolean enabled, int maxSeconds, long maxBytes) {}
