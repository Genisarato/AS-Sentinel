DO $$
DECLARE
    relation RECORD;
    existing_foreign_key RECORD;
BEGIN
    FOR relation IN
        SELECT *
        FROM (VALUES
            ('audit_runs', 'projects', 'project_id', 'fk_audit_runs_project'),
            ('repository_sources', 'projects', 'project_id', 'fk_repository_sources_project'),
            ('scan_configs', 'projects', 'project_id', 'fk_scan_configs_project'),
            ('audit_findings', 'audit_runs', 'audit_run_id', 'fk_audit_findings_audit_run'),
            ('audit_rule_violations', 'audit_findings', 'finding_id', 'fk_audit_rule_violations_finding'),
            ('scan_config_extensions', 'scan_configs', 'scan_config_id', 'fk_scan_config_extensions_scan_config'),
            ('scan_config_exclusions', 'scan_configs', 'scan_config_id', 'fk_scan_config_exclusions_scan_config')
        ) AS relationships(child_table, parent_table, child_column, constraint_name)
    LOOP
        FOR existing_foreign_key IN
            SELECT conname
            FROM pg_constraint
            WHERE contype = 'f'
              AND conrelid = to_regclass(relation.child_table)
              AND confrelid = to_regclass(relation.parent_table)
        LOOP
            EXECUTE format(
                'ALTER TABLE %I DROP CONSTRAINT %I',
                relation.child_table,
                existing_foreign_key.conname
            );
        END LOOP;

        EXECUTE format(
            'ALTER TABLE %I ADD CONSTRAINT %I FOREIGN KEY (%I) REFERENCES %I (id) ON DELETE CASCADE',
            relation.child_table,
            relation.constraint_name,
            relation.child_column,
            relation.parent_table
        );
    END LOOP;
END $$;
