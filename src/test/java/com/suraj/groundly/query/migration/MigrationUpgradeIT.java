package com.suraj.groundly.query.migration;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;

/**
 * Runs the Flyway files one at a time, the way sit, uat and prod receive them, and after each one
 * adds the rows in {@code db/testdata/V<version>.sql}. So every migration is tested over the data
 * the ones before it left, not only on an empty database. A new table needs its own rows there.
 */
class MigrationUpgradeIT {

    private static final String TEST_DATA = "/db/testdata/V%s.sql";
    private static final String HISTORY_TABLE = "flyway_schema_history";

    private static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16");

    @BeforeAll
    static void start() {
        POSTGRES.start();
    }

    @AfterAll
    static void stop() {
        POSTGRES.stop();
    }

    @Test
    void everyMigrationRunsOverTheRowsLeftByTheOnesBefore() throws SQLException, IOException {
        MigrationInfo[] migrations = flyway(null).info().pending();
        assertThat(migrations).isNotEmpty();

        for (MigrationInfo migration : migrations) {
            String version = migration.getVersion().getVersion();
            flyway(version).migrate();
            addRows(version);
        }

        assertThat(flyway(null).validateWithResult().validationSuccessful).isTrue();
        assertThat(flyway(null).info().applied()).hasSameSizeAs(migrations);
        assertThat(emptyTables())
                .as("tables with no rows in db/testdata, so later migrations never meet data")
                .isEmpty();
    }

    private static Flyway flyway(String target) {
        var configuration =
                Flyway.configure()
                        .dataSource(
                                POSTGRES.getJdbcUrl(),
                                POSTGRES.getUsername(),
                                POSTGRES.getPassword())
                        .cleanDisabled(true);
        if (target != null) {
            configuration.target(target);
        }
        return configuration.load();
    }

    private static void addRows(String version) throws SQLException, IOException {
        try (InputStream rows =
                MigrationUpgradeIT.class.getResourceAsStream(TEST_DATA.formatted(version))) {
            if (rows == null) {
                return;
            }
            String sql = new String(rows.readAllBytes(), StandardCharsets.UTF_8);
            try (Connection connection = connect();
                    Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
    }

    private static List<String> emptyTables() throws SQLException {
        List<String> empty = new ArrayList<>();
        try (Connection connection = connect();
                Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet names =
                    statement.executeQuery(
                            "SELECT table_name FROM information_schema.tables"
                                    + " WHERE table_schema = 'public' AND table_type = 'BASE TABLE'"
                                    + " ORDER BY table_name")) {
                while (names.next()) {
                    tables.add(names.getString(1));
                }
            }
            for (String table : tables) {
                if (HISTORY_TABLE.equals(table)) {
                    continue;
                }
                try (ResultSet any =
                        statement.executeQuery("SELECT EXISTS (SELECT 1 FROM " + table + ")")) {
                    any.next();
                    if (!any.getBoolean(1)) {
                        empty.add(table);
                    }
                }
            }
        }
        return empty;
    }

    private static Connection connect() throws SQLException {
        return DriverManager.getConnection(
                POSTGRES.getJdbcUrl(), POSTGRES.getUsername(), POSTGRES.getPassword());
    }
}
