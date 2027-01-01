package com.suraj.groundly.query.config;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Network limits for calls to other services. Each client also sets its own timeout for the whole
 * answer.
 *
 * @param connectTimeout how long to wait for a connection
 * @param responseTimeout how long to wait for the first byte of an answer
 * @param maxConnections connections kept open to each service
 */
@Validated
@ConfigurationProperties(prefix = "app.http")
public record HttpClientProperties(
        @NotNull Duration connectTimeout, @NotNull Duration responseTimeout, int maxConnections) {}
