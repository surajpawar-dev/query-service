package com.suraj.groundly.query.dto;

/**
 * The words heard in a recording.
 *
 * @param text the transcribed text, trimmed
 */
public record TranscriptionResponse(String text) {}
