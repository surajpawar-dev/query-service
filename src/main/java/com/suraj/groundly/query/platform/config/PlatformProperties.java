package com.suraj.groundly.query.platform.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Settings for the shared web, logging and CORS setup, under {@code platform.*}. */
@ConfigurationProperties(prefix = "platform")
public record PlatformProperties(Logging logging, Cors cors, Api api) {

    private static final Duration DEFAULT_SLOW_THRESHOLD = Duration.ofSeconds(1);
    private static final long DEFAULT_CORS_MAX_AGE = 3600;

    public PlatformProperties {
        logging = logging == null ? new Logging(true, DEFAULT_SLOW_THRESHOLD) : logging;
        cors =
                cors == null
                        ? new Cors(List.of(), List.of(), List.of(), DEFAULT_CORS_MAX_AGE)
                        : cors;
        api = api == null ? new Api(null, null, null) : api;
    }

    /**
     * @param aspectEnabled times calls and logs slow ones
     * @param slowThreshold calls slower than this are logged as warnings
     */
    public record Logging(boolean aspectEnabled, Duration slowThreshold) {
        public Logging {
            slowThreshold = slowThreshold == null ? DEFAULT_SLOW_THRESHOLD : slowThreshold;
        }
    }

    /** Browser origins allowed to call the API. Empty means no cross-origin calls. */
    public record Cors(
            List<String> allowedOrigins,
            List<String> allowedMethods,
            List<String> allowedHeaders,
            long maxAgeSeconds) {
        public Cors {
            allowedOrigins = allowedOrigins == null ? List.of() : List.copyOf(allowedOrigins);
            allowedMethods = allowedMethods == null ? List.of() : List.copyOf(allowedMethods);
            allowedHeaders = allowedHeaders == null ? List.of() : List.copyOf(allowedHeaders);
            maxAgeSeconds = maxAgeSeconds <= 0 ? DEFAULT_CORS_MAX_AGE : maxAgeSeconds;
        }
    }

    /** Title, description and version shown in the API docs. */
    public record Api(String title, String description, String version) {}
}
