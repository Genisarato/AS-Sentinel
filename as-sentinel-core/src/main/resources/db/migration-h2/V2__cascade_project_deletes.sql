ALTER TABLE audit_runs
    DROP CONSTRAINT IF EXISTS fk_audit_runs_project;
ALTER TABLE audit_runs
    ADD CONSTRAINT fk_audit_runs_project
    FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE;

ALTER TABLE repository_sources
    DROP CONSTRAINT IF EXISTS fk_repository_sources_project;
ALTER TABLE repository_sources
    ADD CONSTRAINT fk_repository_sources_project
    FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE;

ALTER TABLE scan_configs
    DROP CONSTRAINT IF EXISTS fk_scan_configs_project;
ALTER TABLE scan_configs
    ADD CONSTRAINT fk_scan_configs_project
    FOREIGN KEY (project_id) REFERENCES projects (id) ON DELETE CASCADE;

ALTER TABLE audit_findings
    DROP CONSTRAINT IF EXISTS fk_audit_findings_audit_run;
ALTER TABLE audit_findings
    ADD CONSTRAINT fk_audit_findings_audit_run
    FOREIGN KEY (audit_run_id) REFERENCES audit_runs (id) ON DELETE CASCADE;

ALTER TABLE audit_rule_violations
    DROP CONSTRAINT IF EXISTS fk_audit_rule_violations_finding;
ALTER TABLE audit_rule_violations
    ADD CONSTRAINT fk_audit_rule_violations_finding
    FOREIGN KEY (finding_id) REFERENCES audit_findings (id) ON DELETE CASCADE;

ALTER TABLE scan_config_extensions
    DROP CONSTRAINT IF EXISTS fk_scan_config_extensions_scan_config;
ALTER TABLE scan_config_extensions
    ADD CONSTRAINT fk_scan_config_extensions_scan_config
    FOREIGN KEY (scan_config_id) REFERENCES scan_configs (id) ON DELETE CASCADE;

ALTER TABLE scan_config_exclusions
    DROP CONSTRAINT IF EXISTS fk_scan_config_exclusions_scan_config;
ALTER TABLE scan_config_exclusions
    ADD CONSTRAINT fk_scan_config_exclusions_scan_config
    FOREIGN KEY (scan_config_id) REFERENCES scan_configs (id) ON DELETE CASCADE;
