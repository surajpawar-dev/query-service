package com.suraj.groundly.query.platform.config;

import static org.assertj.core.api.Assertions.assertThat;

import io.awspring.cloud.autoconfigure.s3.S3ClientCustomizer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.DefaultBootstrapContext;

class SettingsBucketAccessTest {

    @AfterEach
    void clear() {
        System.clearProperty(SettingsBucketAccess.PATH_STYLE_PROPERTY);
    }

    @Test
    void realAwsNeedsNoChange() {
        DefaultBootstrapContext context = new DefaultBootstrapContext();

        new SettingsBucketAccess().initialize(context);

        assertThat(context.isRegistered(S3ClientCustomizer.class)).isFalse();
    }

    @Test
    void localStackGetsPathStyleRequests() {
        System.setProperty(SettingsBucketAccess.PATH_STYLE_PROPERTY, "true");
        DefaultBootstrapContext context = new DefaultBootstrapContext();

        new SettingsBucketAccess().initialize(context);

        assertThat(context.isRegistered(S3ClientCustomizer.class)).isTrue();
        assertThat(context.get(S3ClientCustomizer.class)).isNotNull();
    }
}
