package com.suraj.groundly.query.config;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.platform.PlatformConstants;
import java.net.URI;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ClientResponse;
import org.springframework.web.reactive.function.client.ExchangeFunction;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class WebClientConfigTest {

    private final ClientRequest request =
            ClientRequest.create(HttpMethod.GET, URI.create("http://service/x")).build();
    private final AtomicReference<ClientRequest> sent = new AtomicReference<>();
    private final ExchangeFunction capture =
            outgoing -> {
                sent.set(outgoing);
                return Mono.just(ClientResponse.create(HttpStatus.OK).build());
            };

    @Test
    void passesTheCorrelationIdOn() {
        StepVerifier.create(
                        WebClientConfig.correlationIdForwarding()
                                .filter(request, capture)
                                .contextWrite(
                                        context ->
                                                context.put(
                                                        PlatformConstants.MDC_CORRELATION_ID,
                                                        "id-7")))
                .expectNextCount(1)
                .verifyComplete();

        assertThat(sent.get().headers().getFirst(PlatformConstants.CORRELATION_ID_HEADER))
                .isEqualTo("id-7");
    }

    @Test
    void sendsNothingExtraWithoutAnId() {
        StepVerifier.create(WebClientConfig.correlationIdForwarding().filter(request, capture))
                .expectNextCount(1)
                .verifyComplete();

        assertThat(sent.get().headers()).doesNotContainKey(PlatformConstants.CORRELATION_ID_HEADER);
    }

    @Test
    void theJwkSetDefaultsToTheIssuerKeys() {
        assertThat(new SecurityProperties(true, "http://auth//", null, "aud").resolvedJwkSetUri())
                .isEqualTo("http://auth/.well-known/jwks.json");
        assertThat(
                        new SecurityProperties(true, "http://auth", "http://keys", "aud")
                                .resolvedJwkSetUri())
                .isEqualTo("http://keys");
    }
}
