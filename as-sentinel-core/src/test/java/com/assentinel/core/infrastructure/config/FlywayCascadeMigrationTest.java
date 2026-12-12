package com.assentinel.core.infrastructure.config;

import org.flywaydb.core.Flyway;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayCascadeMigrationTest {

    @Test
    void cascadesProjectDeleteThroughAllRelationalData() throws SQLException {
        JdbcDataSource dataSource = new JdbcDataSource();
        dataSource.setURL("jdbc:h2:mem:flyway-cascade-test;DB_CLOSE_DELAY=-1");
        dataSource.setUser("sa");

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration", "classpath:db/migration-h2")
                .load()
                .migrate();

        try (var connection = dataSource.getConnection();
             var statement = connection.createStatement()) {
            statement.execute("""
                    INSERT INTO projects (id, name, repository_url, created_at)
                    VALUES ('00000000-0000-0000-0000-000000000001', 'project',
                            'https://example.com/repo', CURRENT_TIMESTAMP)
                    """);
            statement.execute("""
                    INSERT INTO audit_runs
                        (id, project_id, created_at, directory_path, total_files_scanned,
                         total_violations, project_compliant)
                    VALUES ('00000000-0000-0000-0000-000000000002',
                            '00000000-0000-0000-0000-000000000001',
                            CURRENT_TIMESTAMP, '/workspace/project', 1, 1, FALSE)
                    """);
            statement.execute("""
                    INSERT INTO audit_findings (id, audit_run_id, file_path, compliant)
                    VALUES ('00000000-0000-0000-0000-000000000003',
                            '00000000-0000-0000-0000-000000000002', 'main.py', FALSE)
                    """);
            statement.execute("""
                    INSERT INTO audit_rule_violations
                        (id, finding_id, rule_id, severity, reason, suggestion)
                    VALUES ('00000000-0000-0000-0000-000000000004',
                            '00000000-0000-0000-0000-000000000003',
                            'rule', 'error', 'reason', 'suggestion')
                    """);
            statement.execute("""
                    INSERT INTO repository_sources
                        (id, project_id, repository_url, branch, status, updated_at)
                    VALUES ('00000000-0000-0000-0000-000000000005',
                            '00000000-0000-0000-0000-000000000001',
                            'https://example.com/repo', 'main', 'CLONED', CURRENT_TIMESTAMP)
                    """);
            statement.execute("""
                    INSERT INTO scan_configs
                        (id, project_id, top_k_rules, score_threshold, updated_at)
                    VALUES ('00000000-0000-0000-0000-000000000006',
                            '00000000-0000-0000-0000-000000000001', 3, 0.35, CURRENT_TIMESTAMP)
                    """);
            statement.execute("""
                    INSERT INTO scan_config_extensions (scan_config_id, extension)
                    VALUES ('00000000-0000-0000-0000-000000000006', '.py')
                    """);
            statement.execute("""
                    INSERT INTO scan_config_exclusions (scan_config_id, exclusion)
                    VALUES ('00000000-0000-0000-0000-000000000006', '.git')
                    """);

            statement.execute("""
                    DELETE FROM projects WHERE id = '00000000-0000-0000-0000-000000000001'
                    """);

            assertThat(countRows(statement, "projects")).isZero();
            assertThat(countRows(statement, "audit_runs")).isZero();
            assertThat(countRows(statement, "audit_findings")).isZero();
            assertThat(countRows(statement, "audit_rule_violations")).isZero();
            assertThat(countRows(statement, "repository_sources")).isZero();
            assertThat(countRows(statement, "scan_configs")).isZero();
            assertThat(countRows(statement, "scan_config_extensions")).isZero();
            assertThat(countRows(statement, "scan_config_exclusions")).isZero();
        }
    }

    private int countRows(java.sql.Statement statement, String table) throws SQLException {
        try (var result = statement.executeQuery("SELECT COUNT(*) FROM " + table)) {
            assertThat(result.next()).isTrue();
            return result.getInt(1);
        }
    }
}
