package com.suraj.groundly.query.transcription;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.config.TranscriptionProperties;
import com.suraj.groundly.query.exception.ErrorCode;
import com.suraj.groundly.query.exception.QueryException;
import com.suraj.groundly.query.support.StubServer;
import com.suraj.groundly.query.support.TestResilience;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.util.unit.DataSize;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.test.StepVerifier;

class SpeechToTextClientTest {

    private static final byte[] AUDIO = "fake-opus-bytes".getBytes(StandardCharsets.UTF_8);
    private final StubServer server = new StubServer();

    @AfterEach
    void stop() {
        server.close();
    }

    @Test
    void sendsTheRecordingAsAFileWithTheModelAndLanguage() {
        server.reply(
                SpeechToTextClient.TRANSCRIPTIONS,
                200,
                "application/json",
                "{\"text\":\"  when is the rent due?  \",\"duration\":2.1}");

        StepVerifier.create(
                        client("secret")
                                .transcribe(
                                        AUDIO,
                                        "question.webm",
                                        MediaType.parseMediaType("audio/webm"),
                                        "hi"))
                .expectNext("when is the rent due?")
                .verifyComplete();

        StubServer.Call call = server.calls(SpeechToTextClient.TRANSCRIPTIONS).get(0);
        assertThat(call.header("Authorization")).isEqualTo("Bearer secret");
        assertThat(call.header("Content-Type")).startsWith("multipart/form-data");
        assertThat(call.body())
                .contains("name=\"file\"; filename=\"question.webm\"")
                .contains("Content-Type: audio/webm")
                .contains("fake-opus-bytes")
                .contains("name=\"model\"")
                .contains("whisper-small")
                .contains("name=\"language\"")
                .contains("name=\"response_format\"");
    }

    @Test
    void leavesOutTheLanguageAndKeyWhenNotGiven() {
        server.reply(SpeechToTextClient.TRANSCRIPTIONS, 200, "application/json", "{}");

        StepVerifier.create(
                        client(null)
                                .transcribe(
                                        AUDIO,
                                        "q.ogg",
                                        MediaType.parseMediaType("audio/ogg"),
                                        null))
                .expectNext("")
                .verifyComplete();

        StubServer.Call call = server.calls(SpeechToTextClient.TRANSCRIPTIONS).get(0);
        assertThat(call.header("Authorization")).isNull();
        assertThat(call.body()).doesNotContain("name=\"language\"");
    }

    @Test
    void reportsAFailedTranscription() {
        server.reply(SpeechToTextClient.TRANSCRIPTIONS, 500, "text/plain", "model crashed");

        StepVerifier.create(
                        client(null)
                                .transcribe(
                                        AUDIO,
                                        "q.webm",
                                        MediaType.parseMediaType("audio/webm"),
                                        "en"))
                .expectErrorSatisfies(
                        error ->
                                assertThat(error)
                                        .isInstanceOf(QueryException.class)
                                        .extracting("errorCode")
                                        .isEqualTo(ErrorCode.TRANSCRIPTION_FAILED))
                .verify();
    }

    private SpeechToTextClient client(String apiKey) {
        TranscriptionProperties properties =
                new TranscriptionProperties(
                        true,
                        server.url(),
                        "whisper-small",
                        apiKey,
                        Duration.ofSeconds(5),
                        DataSize.ofMegabytes(1),
                        60);
        return new SpeechToTextClient(WebClient.builder(), properties, TestResilience.noRetries());
    }
}
