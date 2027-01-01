package com.suraj.groundly.query.client.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class BearerTokenForwardingTest {

    private final AtomicReference<ClientRequest> sent = new AtomicReference<>();
    private final ExchangeFunction exchange =
            request -> {
                sent.set(request);
                return Mono.just(ClientResponse.create(HttpStatus.OK).build());
            };
    private final ClientRequest request =
            ClientRequest.create(HttpMethod.POST, URI.create("http://embedding/search")).build();

    @Test
    void passesThePersonsTokenOn() {
        Jwt jwt =
                Jwt.withTokenValue("user-token")
                        .header("alg", "RS256")
                        .subject("user-1")
                        .issuedAt(Instant.now())
                        .expiresAt(Instant.now().plusSeconds(60))
                        .build();
        StepVerifier.create(
                        BearerTokenForwarding.filter()
                                .filter(request, exchange)
                                .contextWrite(
                                        ReactiveSecurityContextHolder.withAuthentication(
                                                new JwtAuthenticationToken(jwt))))
                .expectNextCount(1)
                .verifyComplete();
        assertThat(sent.get().headers().getFirst(HttpHeaders.AUTHORIZATION))
                .isEqualTo("Bearer user-token");
    }

    @Test
    void addsNothingWithoutASignedInPerson() {
        StepVerifier.create(BearerTokenForwarding.filter().filter(request, exchange))
                .expectNextCount(1)
                .verifyComplete();
        assertThat(sent.get().headers().containsKey(HttpHeaders.AUTHORIZATION)).isFalse();
    }
}
