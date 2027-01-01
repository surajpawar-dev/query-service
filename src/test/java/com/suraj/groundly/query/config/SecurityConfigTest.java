package com.suraj.groundly.query.config;

import static org.springframework.security.test.web.reactive.server.SecurityMockServerConfigurers.mockJwt;

import com.suraj.groundly.query.support.PostgresSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.reactive.server.WebTestClient;

@SpringBootTest(
        properties = {"security.jwt.enabled=true", "security.jwt.issuer-uri=http://auth.test"})
@AutoConfigureWebTestClient
class SecurityConfigTest extends PostgresSupport {

    @Autowired private WebTestClient client;

    @Test
    void questionsNeedAToken() {
        client.post()
                .uri("/api/v1/query/stream")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("{\"question\":\"What is due?\"}")
                .exchange()
                .expectStatus()
                .isUnauthorized()
                .expectHeader()
                .contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.code")
                .isEqualTo("UNAUTHORIZED");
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
    void aTokenForAnotherAudienceIsRejected() {
        Jwt jwt =
                Jwt.withTokenValue("t")
                        .header("alg", "none")
                        .audience(java.util.List.of("someone-else"))
                        .build();

        org.assertj.core.api.Assertions.assertThat(
                        SecurityConfig.audienceValidator("groundly").validate(jwt).hasErrors())
                .isTrue();
    }

    @Test
    void healthStaysOpen() {
        client.get().uri("/actuator/health").exchange().expectStatus().isOk();
    }
}
