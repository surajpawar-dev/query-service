package com.suraj.groundly.query.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SchemaGuardTest {

    @ParameterizedTest
    @ValueSource(strings = {"validate", "none", " Validate "})
    void startsWhenHibernateOnlyChecksTheTables(String mode) {
        assertThatCode(() -> SchemaGuard.check(mode)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"update", "create", "create-drop", ""})
    void refusesToStartWhenHibernateCouldChangeTables(String mode) {
        assertThatThrownBy(() -> SchemaGuard.check(mode))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Flyway");
    }
}
