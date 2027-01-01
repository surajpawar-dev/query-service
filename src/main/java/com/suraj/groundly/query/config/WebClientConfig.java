package com.suraj.groundly.query.config;

import com.suraj.groundly.query.platform.PlatformConstants;
import io.netty.channel.ChannelOption;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.web.reactive.function.client.WebClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import reactor.netty.resources.ConnectionProvider;

/** One connection pool for calls to other services; each client clones this builder. */
@Configuration
class WebClientConfig {

    private static final String POOL_NAME = "groundly-query-outbound";

    @Bean(destroyMethod = "dispose")
    ConnectionProvider outboundConnections(HttpClientProperties properties) {
        return ConnectionProvider.builder(POOL_NAME)
                .maxConnections(properties.maxConnections())
                .build();
    }

    @Bean
    WebClient.Builder webClientBuilder(
            HttpClientProperties properties,
            ConnectionProvider outboundConnections,
            ObjectProvider<WebClientCustomizer> customizers) {
        HttpClient httpClient =
                HttpClient.create(outboundConnections)
                        .option(
                                ChannelOption.CONNECT_TIMEOUT_MILLIS,
                                Math.toIntExact(properties.connectTimeout().toMillis()))
                        .responseTimeout(properties.responseTimeout());
        WebClient.Builder builder =
                WebClient.builder()
                        .clientConnector(new ReactorClientHttpConnector(httpClient))
                        .filter(correlationIdForwarding());
        // Spring's own customizers add tracing and client metrics to every outbound call
        customizers.orderedStream().forEach(customizer -> customizer.customize(builder));
        return builder;
    }

    /** Sends the request's correlation id on, so one question can be followed across services. */
    static ExchangeFilterFunction correlationIdForwarding() {
        return (request, next) ->
                Mono.deferContextual(
                        context -> {
                            String id =
                                    context.getOrDefault(
                                            PlatformConstants.MDC_CORRELATION_ID, null);
                            if (id == null) {
                                return next.exchange(request);
                            }
                            return next.exchange(
                                    ClientRequest.from(request)
                                            .header(PlatformConstants.CORRELATION_ID_HEADER, id)
                                            .build());
                        });
    }
}
