package com.assentinel.core.infrastructure.adapter.out.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

public record ProjectAuditResponse(
    @JsonProperty("directory_path") String directoryPath,
    @JsonProperty("total_files_scanned") int totalFilesScanned,
    @JsonProperty("total_files_failed") int totalFilesFailed,
    @JsonProperty("total_violations") int totalViolations,
    @JsonProperty("is_project_compliant") boolean projectCompliant,
    @JsonProperty("is_complete") boolean complete,
    @JsonProperty("project_violations") List<RuleViolation> projectViolations,
    List<FileAnalysisError> errors,
    List<FileValidationResult> results
) {
    public ProjectAuditResponse {
        projectViolations = projectViolations == null ? List.of() : List.copyOf(projectViolations);
        errors = errors == null ? List.of() : List.copyOf(errors);
        results = results == null ? List.of() : List.copyOf(results);
    }
}
