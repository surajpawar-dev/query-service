package com.suraj.rag.query.config;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class SecurityConfigTest {

    @Autowired private WebTestClient client;

    @Test
    void questionsNeedAToken() {
        client.post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"question\":\"What is due?\"}")
                .exchange()
                .expectStatus()
                .isUnauthorized();
    }

    @Test
    void aTokenGetsPastTheCheck() {
        client.mutateWith(mockJwt())
                .post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{}")
                .exchange()
                .expectStatus()
                .isBadRequest();
    }

    @Test
    void healthStaysOpen() {
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}
