package com.suraj.groundly.query.client.embedding;

import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.AbstractOAuth2TokenAuthenticationToken;
import org.springframework.web.reactive.function.client.ClientRequest;
import org.springframework.web.reactive.function.client.ExchangeFilterFunction;

/**
 * Passes the signed-in person's token on to the embedding service, so it sees the same person and
 * applies the same rules. With login off there is no token and nothing is added.
 */
final class BearerTokenForwarding {

    private BearerTokenForwarding() {}

    static ExchangeFilterFunction filter() {
        return (request, next) ->
                ReactiveSecurityContextHolder.getContext()
                        .map(SecurityContext::getAuthentication)
                        .filter(AbstractOAuth2TokenAuthenticationToken.class::isInstance)
                        .map(
                                authentication ->
                                        ((AbstractOAuth2TokenAuthenticationToken<?>) authentication)
                                                .getToken()
                                                .getTokenValue())
                        .map(
                                token ->
                                        ClientRequest.from(request)
                                                .headers(
                                                        headers -> {
                                                            if (!headers.containsKey(
                                                                    HttpHeaders.AUTHORIZATION)) {
                                                                headers.setBearerAuth(token);
                                                            }
                                                        })
                                                .build())
                        .defaultIfEmpty(request)
                        .flatMap(next::exchange);
    }
}
