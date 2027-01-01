package com.suraj.groundly.query.config;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;
import org.springframework.validation.annotation.Validated;

/**
 * Speech to text on the server, for browsers that cannot transcribe by themselves. It calls any
 * server with an OpenAI-compatible {@code /v1/audio/transcriptions} endpoint, such as
 * faster-whisper-server, whisper.cpp or LocalAI. Off by default; the UI then uses the browser's own
 * speech recognition.
 *
 * @param enabled whether the endpoint is turned on
 * @param baseUrl the transcription server, without the {@code /v1/...} path
 * @param model the model name the server expects
 * @param apiKey sent as a bearer token when set
 * @param requestTimeout how long one transcription may take
 * @param maxAudioSize the largest recording accepted
 * @param maxSeconds the longest recording the UI allows
 */
@Validated
@ConfigurationProperties(prefix = "app.transcription")
public record TranscriptionProperties(
        boolean enabled,
        String baseUrl,
        @NotNull String model,
        String apiKey,
        @NotNull Duration requestTimeout,
        @NotNull DataSize maxAudioSize,
        @Positive int maxSeconds) {

    public boolean hasApiKey() {
        return apiKey != null && !apiKey.isBlank();
    }
}
