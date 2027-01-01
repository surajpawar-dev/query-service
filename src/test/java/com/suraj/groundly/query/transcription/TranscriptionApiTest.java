package com.suraj.groundly.query.transcription;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.suraj.groundly.query.support.PostgresSupport;
import com.suraj.groundly.query.support.StubServer;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.MultipartBodyBuilder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;

@SpringBootTest(
        properties = {
            "security.jwt.enabled=true",
            "security.jwt.issuer-uri=http://auth.test",
            "app.transcription.enabled=true",
            "app.transcription.max-audio-size=64B",
            "app.transcription.max-seconds=90"
        })
@AutoConfigureWebTestClient
class TranscriptionApiTest extends PostgresSupport {

    private static final String TRANSCRIPTIONS = "/api/v1/transcriptions";
    private static final StubServer SPEECH = new StubServer();

    @Autowired private WebTestClient client;

    @DynamicPropertySource
    static void speechServer(DynamicPropertyRegistry registry) {
        registry.add("app.transcription.base-url", SPEECH::url);
    }

    @AfterAll
    static void stop() {
        SPEECH.close();
    }

    @BeforeEach
    void answer() {
        SPEECH.reset();
        SPEECH.reply(
                SpeechToTextClient.TRANSCRIPTIONS,
                200,
                "application/json",
                "{\"text\":\"kiraya kab dena hai\"}");
    }

    @Test
    void tellsTheUiWhetherServerTranscriptionIsOn() {
        client.mutateWith(mockJwt())
                .get()
                .uri(TRANSCRIPTIONS + "/config")
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.enabled")
                .isEqualTo(true)
                .jsonPath("$.maxSeconds")
                .isEqualTo(90)
                .jsonPath("$.maxBytes")
                .isEqualTo(64);
    }

    @Test
    void turnsARecordingIntoText() {
        client.mutateWith(mockJwt())
                .post()
                .uri(TRANSCRIPTIONS)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(
                        BodyInserters.fromMultipartData(
                                recording("audio/webm", "small", "hi-IN").build()))
                .exchange()
                .expectStatus()
                .isOk()
                .expectBody()
                .jsonPath("$.text")
                .isEqualTo("kiraya kab dena hai");

        String sent = SPEECH.calls(SpeechToTextClient.TRANSCRIPTIONS).get(0).body();
        assertThat(sent).contains("name=\"language\"").contains("\r\n\r\nhi\r\n");
    }

    @Test
    void refusesARecordingThatIsTooLong() {
        post(recording("audio/webm", "x".repeat(200), null), HttpStatus.PAYLOAD_TOO_LARGE);
        assertThat(SPEECH.calls()).isEmpty();
    }

    @Test
    void refusesAFileThatIsNotAudio() {
        post(recording("text/plain", "hello", null), HttpStatus.UNSUPPORTED_MEDIA_TYPE);
    }

    @Test
    void needsSignIn() {
        client.post()
                .uri(TRANSCRIPTIONS)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(recording("audio/webm", "a", null).build()))
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    private void post(MultipartBodyBuilder body, HttpStatus expected) {
        client.mutateWith(mockJwt())
                .post()
                .uri(TRANSCRIPTIONS)
                .contentType(MediaType.MULTIPART_FORM_DATA)
                .body(BodyInserters.fromMultipartData(body.build()))
                .exchange()
                .expectStatus()
                .isEqualTo(expected);
    }

    private static MultipartBodyBuilder recording(String type, String content, String language) {
        MultipartBodyBuilder body = new MultipartBodyBuilder();
        body.part(
                        "audio",
                        new ByteArrayResource(content.getBytes(StandardCharsets.UTF_8)) {
                            @Override
                            public String getFilename() {
                                return "question.webm";
                            }
                        })
                .contentType(MediaType.parseMediaType(type));
        if (language != null) {
            body.part("language", language);
        }
        return body;
    }
}
