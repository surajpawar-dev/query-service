package com.suraj.groundly.query.config;

import com.suraj.groundly.query.common.ApiPaths;
import com.suraj.groundly.query.platform.security.ProblemSecurityHandlers;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusReactiveJwtDecoder;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.web.cors.reactive.CorsConfigurationSource;

/**
 * With {@code SECURITY_JWT_ENABLED=true} every question needs a token from groundly-auth-service,
 * and the token is passed on to the embedding service, which only searches that person's documents.
 */
@Configuration
@EnableWebFluxSecurity
class SecurityConfig {

    private static final String[] OPEN_PATHS = {
        ApiPaths.ACTUATOR_HEALTH_ROOT,
        ApiPaths.ACTUATOR_HEALTH,
        ApiPaths.ACTUATOR_INFO,
        ApiPaths.ACTUATOR_PROMETHEUS,
        ApiPaths.OPENAPI,
        ApiPaths.SWAGGER_UI,
        ApiPaths.SWAGGER_HTML
    };

    private static final String INVALID_TOKEN = "invalid_token";
    private static final String WRONG_AUDIENCE = "The token is not meant for this platform";

    @Bean
    SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http,
            SecurityProperties securityProperties,
            ProblemSecurityHandlers problemHandlers,
            CorsConfigurationSource corsConfigurationSource) {
        http.csrf(ServerHttpSecurity.CsrfSpec::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource))
                .httpBasic(ServerHttpSecurity.HttpBasicSpec::disable)
                .formLogin(ServerHttpSecurity.FormLoginSpec::disable)
                .exceptionHandling(
                        errors ->
                                errors.authenticationEntryPoint(problemHandlers.entryPoint())
                                        .accessDeniedHandler(
                                                problemHandlers.accessDeniedHandler()));
        if (securityProperties.enabled()) {
            http.authorizeExchange(
                            exchanges ->
                                    exchanges
                                            .pathMatchers(OPEN_PATHS)
                                            .permitAll()
                                            .pathMatchers(HttpMethod.GET, ApiPaths.SHARED_VIEW)
                                            .permitAll()
                                            // Slack signs its requests; the Slack controller checks
                                            // the signature instead of a token.
                                            .pathMatchers(HttpMethod.POST, ApiPaths.SLACK_ALL)
                                            .permitAll()
                                            .anyExchange()
                                            .authenticated())
                    .oauth2ResourceServer(
                            oauth2 ->
                                    oauth2.jwt(Customizer.withDefaults())
                                            .authenticationEntryPoint(problemHandlers.entryPoint())
                                            .accessDeniedHandler(
                                                    problemHandlers.accessDeniedHandler()));
        } else {
            http.authorizeExchange(exchanges -> exchanges.anyExchange().permitAll());
        }
        return http.build();
    }

    /**
     * Checks tokens from groundly-auth-service: signature (keys fetched on first use and cached),
     * expiry, issuer and audience.
     */
    @Bean
    @ConditionalOnProperty(prefix = "security.jwt", name = "enabled", havingValue = "true")
    ReactiveJwtDecoder reactiveJwtDecoder(SecurityProperties properties) {
        NimbusReactiveJwtDecoder decoder =
                NimbusReactiveJwtDecoder.withJwkSetUri(properties.resolvedJwkSetUri()).build();
        decoder.setJwtValidator(
                new DelegatingOAuth2TokenValidator<>(
                        JwtValidators.createDefaultWithIssuer(properties.issuerUri()),
                        audienceValidator(properties.audience())));
        return decoder;
    }

    /** Accepts only tokens issued for this platform. */
    static OAuth2TokenValidator<Jwt> audienceValidator(String audience) {
        return jwt -> {
            List<String> audiences = jwt.getAudience();
            return audiences != null && audiences.contains(audience)
                    ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(
                            new OAuth2Error(INVALID_TOKEN, WRONG_AUDIENCE, null));
        };
    }
}
