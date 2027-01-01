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
            statement.execute("""
                    CREATE TABLE audit_runs (
                        id UUID PRIMARY KEY,
                        directory_path VARCHAR(255) NOT NULL,
                        total_files_scanned INTEGER NOT NULL,
                        total_violations INTEGER NOT NULL,
                        project_compliant BOOLEAN NOT NULL
                    )
                    """);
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
            try (var migrationColumns = statement.executeQuery(
                    "SELECT total_files_failed, is_complete FROM audit_runs")) {
                assertThat(migrationColumns.getMetaData().getColumnCount()).isEqualTo(2);
            }
        }
        assertThat(flyway.info().current().getVersion().getVersion()).isEqualTo("4");
    }
}
