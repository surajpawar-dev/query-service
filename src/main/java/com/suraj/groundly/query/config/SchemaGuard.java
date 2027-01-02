package com.suraj.groundly.query.config;

import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/**
 * Stops the service from starting when Hibernate is allowed to change tables. Tables are created
 * and changed only by the numbered Flyway files in {@code db/migration}, so every environment gets
 * exactly the same schema in the same order.
 */
@Configuration(proxyBeanMethods = false)
public class SchemaGuard {

    static final String DDL_AUTO_PROPERTY = "spring.jpa.hibernate.ddl-auto";
    static final Set<String> ALLOWED = Set.of("validate", "none");

    SchemaGuard(@Value("${" + DDL_AUTO_PROPERTY + ":validate}") String ddlAuto) {
        check(ddlAuto);
    }

    static void check(String ddlAuto) {
        String mode = ddlAuto == null ? "" : ddlAuto.trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED.contains(mode)) {
            throw new IllegalStateException(
                    DDL_AUTO_PROPERTY
                            + " is '"
                            + ddlAuto
                            + "', but tables are changed only by the Flyway files in"
                            + " db/migration. Set it to validate.");
        }
    }
}
