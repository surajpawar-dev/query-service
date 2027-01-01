package com.suraj.groundly.query.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Checking the tokens that groundly-auth-service signs.
 *
 * @param enabled when false every request is allowed, as before login existed
 * @param issuerUri expected {@code iss} claim; the same value as {@code AUTH_ISSUER}
 * @param jwkSetUri where the public keys are; defaults to {@code
 *     <issuer-uri>/.well-known/jwks.json}
 * @param audience expected {@code aud} claim
 */
@ConfigurationProperties(prefix = "security.jwt")
public record SecurityProperties(
        boolean enabled,
        @DefaultValue("http://localhost:8084") String issuerUri,
        String jwkSetUri,
        @DefaultValue("groundly") String audience) {

    private static final String WELL_KNOWN_JWKS = "/.well-known/jwks.json";

    public String resolvedJwkSetUri() {
        if (jwkSetUri != null && !jwkSetUri.isBlank()) {
            return jwkSetUri;
        }
        return stripTrailingSlashes(issuerUri) + WELL_KNOWN_JWKS;
    }

    private static String stripTrailingSlashes(String uri) {
        int end = uri.length();
        while (end > 0 && uri.charAt(end - 1) == '/') {
            end--;
        }
        return uri.substring(0, end);
    }
}
