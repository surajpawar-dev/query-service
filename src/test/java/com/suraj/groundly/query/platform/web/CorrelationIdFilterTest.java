package com.suraj.groundly.query.platform.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.suraj.groundly.query.platform.PlatformConstants;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

class CorrelationIdFilterTest {

    private final CorrelationIdFilter filter = new CorrelationIdFilter();

    @Test
    void keepsASafeIdFromTheCaller() {
        MockServerWebExchange exchange =
                MockServerWebExchange.from(
                        MockServerHttpRequest.get("/x")
                                .header(PlatformConstants.CORRELATION_ID_HEADER, "abc-123"));
        AtomicReference<String> fromContext = new AtomicReference<>();

        StepVerifier.create(
                        filter.filter(
                                exchange,
                                current ->
                                        Mono.deferContextual(
                                                        context -> {
                                                            fromContext.set(
                                                                    context.get(
                                                                            PlatformConstants
                                                                                    .MDC_CORRELATION_ID));
                                                            return Mono.empty();
                                                        })
                                                .then()))
                .verifyComplete();

        assertThat(fromContext).hasValue("abc-123");
        assertThat(CorrelationIds.of(exchange)).isEqualTo("abc-123");
        assertThat(
                        exchange.getResponse()
                                .getHeaders()
                                .getFirst(PlatformConstants.CORRELATION_ID_HEADER))
                .isEqualTo("abc-123");
    }

    @Test
    void replacesAnUnsafeOrMissingId() {
        assertThat(CorrelationIdFilter.resolve("bad id\nwith newline"))
                .isNotEqualTo("bad id\nwith newline")
                .hasSize(36);
        assertThat(CorrelationIdFilter.resolve(null)).hasSize(36);
        assertThat(CorrelationIdFilter.resolve("x".repeat(65))).hasSize(36);
    }
}
