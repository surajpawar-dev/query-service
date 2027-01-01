package com.suraj.groundly.query.transcription;

import com.suraj.groundly.query.config.TranscriptionProperties;
import com.suraj.groundly.query.dto.TranscriptionConfigResponse;
import com.suraj.groundly.query.dto.TranscriptionResponse;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.MediaType;
import org.springframework.http.codec.multipart.FilePart;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Mono;

/** Checks a recording and hands it to the transcription server. */
@Service
public class TranscriptionService {

    private static final Set<String> AUDIO_TYPES =
            Set.of(
                    "audio/webm",
                    "audio/ogg",
                    "audio/mp4",
                    "audio/mpeg",
                    "audio/wav",
                    "audio/x-wav");
    private static final Pattern LANGUAGE = Pattern.compile("^[a-z]{2,3}$");
    private static final String DEFAULT_FILENAME = "question.webm";

    private final TranscriptionProperties properties;
    private final ObjectProvider<SpeechToTextClient> client;

    public TranscriptionService(
            TranscriptionProperties properties, ObjectProvider<SpeechToTextClient> client) {
        this.properties = properties;
        this.client = client;
    }

    public TranscriptionConfigResponse config() {
        return new TranscriptionConfigResponse(
                isEnabled(), properties.maxSeconds(), properties.maxAudioSize().toBytes());
    }

    public Mono<TranscriptionResponse> transcribe(FilePart audio, String language) {
        SpeechToTextClient speechToText = client.getIfAvailable();
        if (!isEnabled() || speechToText == null) {
            return Mono.error(new QueryException(ErrorCode.TRANSCRIPTION_DISABLED));
        }
        MediaType contentType = audio.headers().getContentType();
        if (contentType == null || !AUDIO_TYPES.contains(baseType(contentType))) {
            return Mono.error(new QueryException(ErrorCode.AUDIO_TYPE_NOT_SUPPORTED));
        }
        int limit = (int) Math.min(Integer.MAX_VALUE, properties.maxAudioSize().toBytes());
        return DataBufferUtils.join(audio.content(), limit)
                .map(
                        buffer -> {
                            byte[] bytes = new byte[buffer.readableByteCount()];
                            buffer.read(bytes);
                            DataBufferUtils.release(buffer);
                            return bytes;
                        })
                .onErrorMap(
                        DataBufferLimitException.class,
                        exception -> new QueryException(ErrorCode.AUDIO_TOO_LARGE))
                .filter(bytes -> bytes.length > 0)
                .switchIfEmpty(Mono.error(new QueryException(ErrorCode.AUDIO_EMPTY)))
                .flatMap(
                        bytes ->
                                speechToText.transcribe(
                                        bytes,
                                        filename(audio),
                                        contentType,
                                        languageHint(language)))
                .map(TranscriptionResponse::new);
    }

    private boolean isEnabled() {
        return properties.enabled();
    }

    private static String baseType(MediaType type) {
        return (type.getType() + "/" + type.getSubtype()).toLowerCase(Locale.ROOT);
    }

    private static String filename(FilePart audio) {
        String name = audio.filename();
        return name == null || name.isBlank() ? DEFAULT_FILENAME : name;
    }

    /** Turns a browser language such as {@code hi-IN} into the two-letter hint Whisper takes. */
    static String languageHint(String language) {
        if (language == null || language.isBlank()) {
            return null;
        }
        String primary = language.trim().split("[-_]")[0].toLowerCase(Locale.ROOT);
        return LANGUAGE.matcher(primary).matches() ? primary : null;
    }
}
