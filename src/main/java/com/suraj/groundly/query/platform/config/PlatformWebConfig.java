package com.suraj.groundly.query.platform.config;

import com.suraj.groundly.query.platform.PlatformConstants;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;

/** CORS and API docs. */
@Configuration
@EnableConfigurationProperties(PlatformProperties.class)
public class PlatformWebConfig {

    private static final String BEARER_SCHEME = "bearerAuth";
    private static final String ALL_PATHS = "/**";
    private static final List<String> DEFAULT_METHODS =
            List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS");
    private static final List<String> DEFAULT_HEADERS =
            List.of(
                    HttpHeaders.AUTHORIZATION,
                    HttpHeaders.CONTENT_TYPE,
                    PlatformConstants.CORRELATION_ID_HEADER);

    @Bean
    CorsConfigurationSource corsConfigurationSource(PlatformProperties properties) {
        PlatformProperties.Cors cors = properties.cors();
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(cors.allowedOrigins());
        configuration.setAllowedMethods(
                cors.allowedMethods().isEmpty() ? DEFAULT_METHODS : cors.allowedMethods());
        configuration.setAllowedHeaders(
                cors.allowedHeaders().isEmpty() ? DEFAULT_HEADERS : cors.allowedHeaders());
        configuration.setExposedHeaders(List.of(PlatformConstants.CORRELATION_ID_HEADER));
        configuration.setMaxAge(cors.maxAgeSeconds());
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration(ALL_PATHS, configuration);
        return source;
    }

    @Bean
    OpenAPI openApi(PlatformProperties properties) {
        PlatformProperties.Api api = properties.api();
        return new OpenAPI()
                .info(
                        new Info()
                                .title(api.title())
                                .description(api.description())
                                .version(api.version()))
                .components(
                        new Components()
                                .addSecuritySchemes(
                                        BEARER_SCHEME,
                                        new SecurityScheme()
                                                .type(SecurityScheme.Type.HTTP)
                                                .scheme("bearer")
                                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_SCHEME));
    }
}
