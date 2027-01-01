package com.suraj.groundly.query.platform.config;

import io.awspring.cloud.autoconfigure.s3.S3ClientCustomizer;
import java.util.Optional;
import org.springframework.boot.BootstrapRegistry;
import org.springframework.boot.BootstrapRegistryInitializer;

/**
 * Lets the settings bucket of the dev, sit, uat and prod profiles be read from LocalStack.
 *
 * <p>The settings file is read before the application starts, by an S3 client that ignores the
 * usual path-style setting. LocalStack only answers path-style requests on localhost, so with
 * {@code CONFIG_BUCKET_PATH_STYLE=true} this client asks for {@code host/bucket/key} instead of
 * {@code bucket.host/key}. Real AWS needs neither the variable nor this class.
 */
public class SettingsBucketAccess implements BootstrapRegistryInitializer {

    public static final String PATH_STYLE_VARIABLE = "CONFIG_BUCKET_PATH_STYLE";
    public static final String PATH_STYLE_PROPERTY = "config.bucket.path-style";

    @Override
    public void initialize(BootstrapRegistry registry) {
        if (pathStyle()) {
            registry.registerIfAbsent(
                    S3ClientCustomizer.class, context -> builder -> builder.forcePathStyle(true));
        }
    }

    static boolean pathStyle() {
        return Boolean.parseBoolean(
                Optional.ofNullable(System.getProperty(PATH_STYLE_PROPERTY))
                        .orElseGet(() -> System.getenv(PATH_STYLE_VARIABLE)));
    }
}
