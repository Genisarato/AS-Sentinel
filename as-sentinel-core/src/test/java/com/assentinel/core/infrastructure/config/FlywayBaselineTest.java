package com.assentinel.core.infrastructure.config;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayBaselineTest {

    @Test
    void baselinesAnExistingDatabaseWithoutReplayingInitialMigration() throws SQLException {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:flyway-baseline-test;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");

        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE existing_data (payload VARCHAR(40) NOT NULL)");
            statement.execute("INSERT INTO existing_data (payload) VALUES ('preserve-me')");
            statement.execute("CREATE TABLE projects (id UUID PRIMARY KEY)");
        }

        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("1")
                .load();
        flyway.migrate();

        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            try (var existingRows = statement.executeQuery(
                     "SELECT payload FROM existing_data")) {
                assertThat(existingRows.next()).isTrue();
                 assertThat(existingRows.getString("payload")).isEqualTo("preserve-me");
            }
            try (var initialMigrationTable = statement.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.tables "
                            + "WHERE LOWER(table_name) = 'audit_runs'")) {
                assertThat(initialMigrationTable.next()).isTrue();
                assertThat(initialMigrationTable.getInt(1)).isZero();
            }
        }
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("3");
    }
}
