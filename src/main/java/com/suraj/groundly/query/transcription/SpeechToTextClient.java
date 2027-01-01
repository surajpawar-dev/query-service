package com.suraj.groundly.query.transcription;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.suraj.groundly.query.common.ResilienceNames;
import com.suraj.groundly.query.config.TranscriptionProperties;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.platform.error.ApplicationException;
import com.suraj.groundly.query.platform.resilience.ReactiveResilience;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/** Sends a recording to an OpenAI-compatible transcription server and returns the text. */
@Component
@ConditionalOnProperty(prefix = "app.transcription", name = "enabled", havingValue = "true")
public class SpeechToTextClient {

    static final String TRANSCRIPTIONS = "/v1/audio/transcriptions";
    private static final String FIELD_FILE = "file";
    private static final String FIELD_MODEL = "model";
    private static final String FIELD_LANGUAGE = "language";
    private static final String FIELD_FORMAT = "response_format";
    private static final String FORMAT_JSON = "json";

    private final WebClient webClient;
    private final TranscriptionProperties properties;
    private final ReactiveResilience resilience;

    public SpeechToTextClient(
            WebClient.Builder webClientBuilder,
            TranscriptionProperties properties,
            ReactiveResilience resilience) {
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new IllegalStateException(
                    "app.transcription.base-url (TRANSCRIPTION_BASE_URL) is required when"
                            + " transcription is enabled");
        }
        this.properties = properties;
        this.resilience = resilience;
        WebClient.Builder builder = webClientBuilder.clone().baseUrl(properties.baseUrl());
        if (properties.hasApiKey()) {
            builder.defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + properties.apiKey());
        }
        this.webClient = builder.build();
    }

    /**
     * Transcribes one recording.
     *
     * @param audio the recorded bytes
     * @param filename the name sent with the file; servers use its extension to pick a decoder
     * @param contentType the recording's type, such as {@code audio/webm}
     * @param language a two-letter language hint, or {@code null} to let the server detect it
     */
    public Mono<String> transcribe(
            byte[] audio, String filename, MediaType contentType, String language) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part(FIELD_FILE, new NamedBytes(audio, filename)).contentType(contentType);
        body.part(FIELD_MODEL, properties.model());
        body.part(FIELD_FORMAT, FORMAT_JSON);
        if (language != null && !language.isBlank()) {
            body.part(FIELD_LANGUAGE, language);
        }
        Mono<String> call =
                webClient
                        .post()
                        .uri(TRANSCRIPTIONS)
                        .contentType(MediaType.MULTIPART_FORM_DATA)
                        .body(BodyInserters.fromMultipartData(body.build()))
                        .retrieve()
                        .bodyToMono(Transcript.class)
                        .map(
                                transcript ->
                                        transcript.text() == null ? "" : transcript.text().trim())
                        .timeout(properties.requestTimeout());
        return resilience
                .mono(ResilienceNames.TRANSCRIPTION, call)
                .onErrorMap(
                        exception -> !(exception instanceof ApplicationException),
                        exception -> new QueryException(ErrorCode.TRANSCRIPTION_FAILED, exception));
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Transcript(String text) {}

    /** Bytes with a file name, so the part is sent as a file. */
    private static final class NamedBytes extends ByteArrayResource {

        private final String filename;

        NamedBytes(byte[] bytes, String filename) {
            super(bytes);
            this.filename = filename;
        }

        @Override
        public String getFilename() {
            return filename;
        }

        @Override
        public boolean equals(Object other) {
            return super.equals(other)
                    && other instanceof NamedBytes named
                    && filename.equals(named.filename);
        }

        @Override
        public int hashCode() {
            return 31 * super.hashCode() + filename.hashCode();
        }
    }
}
