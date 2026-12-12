CREATE TABLE projects (
    id UUID NOT NULL,
    name VARCHAR(255) NOT NULL,
    repository_url VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_projects PRIMARY KEY (id)
);

CREATE TABLE audit_runs (
    id UUID NOT NULL,
    project_id UUID NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    directory_path VARCHAR(255) NOT NULL,
    total_files_scanned INTEGER NOT NULL,
    total_violations INTEGER NOT NULL,
    project_compliant BOOLEAN NOT NULL,
    CONSTRAINT pk_audit_runs PRIMARY KEY (id),
    CONSTRAINT fk_audit_runs_project
        FOREIGN KEY (project_id) REFERENCES projects (id)
);

CREATE INDEX idx_audit_runs_project_id ON audit_runs (project_id);

CREATE TABLE audit_findings (
    id UUID NOT NULL,
    audit_run_id UUID NOT NULL,
    file_path VARCHAR(255) NOT NULL,
    compliant BOOLEAN NOT NULL,
    CONSTRAINT pk_audit_findings PRIMARY KEY (id),
    CONSTRAINT fk_audit_findings_audit_run
        FOREIGN KEY (audit_run_id) REFERENCES audit_runs (id)
);

CREATE INDEX idx_audit_findings_audit_run_id ON audit_findings (audit_run_id);

CREATE TABLE audit_rule_violations (
    id UUID NOT NULL,
    finding_id UUID NOT NULL,
    rule_id VARCHAR(255) NOT NULL,
    severity VARCHAR(255) NOT NULL,
    reason TEXT NOT NULL,
    suggestion TEXT NOT NULL,
    CONSTRAINT pk_audit_rule_violations PRIMARY KEY (id),
    CONSTRAINT fk_audit_rule_violations_finding
        FOREIGN KEY (finding_id) REFERENCES audit_findings (id)
);

CREATE INDEX idx_audit_rule_violations_finding_id
    ON audit_rule_violations (finding_id);

CREATE TABLE repository_sources (
    id UUID NOT NULL,
    project_id UUID NOT NULL,
    repository_url VARCHAR(255) NOT NULL,
    branch VARCHAR(255) NOT NULL,
    local_directory VARCHAR(255),
    status VARCHAR(255) NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_repository_sources PRIMARY KEY (id),
    CONSTRAINT uk_repository_sources_project_id UNIQUE (project_id),
    CONSTRAINT fk_repository_sources_project
        FOREIGN KEY (project_id) REFERENCES projects (id)
);

CREATE TABLE scan_configs (
    id UUID NOT NULL,
    project_id UUID NOT NULL,
    top_k_rules INTEGER NOT NULL,
    score_threshold DOUBLE PRECISION NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_scan_configs PRIMARY KEY (id),
    CONSTRAINT uk_scan_configs_project_id UNIQUE (project_id),
    CONSTRAINT fk_scan_configs_project
        FOREIGN KEY (project_id) REFERENCES projects (id)
);

CREATE TABLE scan_config_extensions (
    scan_config_id UUID NOT NULL,
    extension VARCHAR(255) NOT NULL,
    CONSTRAINT pk_scan_config_extensions PRIMARY KEY (scan_config_id, extension),
    CONSTRAINT fk_scan_config_extensions_scan_config
        FOREIGN KEY (scan_config_id) REFERENCES scan_configs (id)
);

CREATE TABLE scan_config_exclusions (
    scan_config_id UUID NOT NULL,
    exclusion VARCHAR(255) NOT NULL,
    CONSTRAINT pk_scan_config_exclusions PRIMARY KEY (scan_config_id, exclusion),
    CONSTRAINT fk_scan_config_exclusions_scan_config
        FOREIGN KEY (scan_config_id) REFERENCES scan_configs (id)
);
