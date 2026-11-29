package com.assentinel.core.infrastructure.adapter.out.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

public record ProjectAuditRequest(
    @JsonProperty("directory_path") String directoryPath,
    @JsonProperty("top_k_rules") int topKRules,
    @JsonProperty("score_threshold") double scoreThreshold,
    @JsonProperty("extensions") List<String> extensions,
    @JsonProperty("exclusions") List<String> exclusions
) {
    public ProjectAuditRequest {
        extensions = extensions == null || extensions.isEmpty()
                ? List.of(".py")
                : List.copyOf(extensions);
        exclusions = exclusions == null ? List.of() : List.copyOf(exclusions);
    }

    public ProjectAuditRequest(String directoryPath, int topKRules, double scoreThreshold) {
        this(directoryPath, topKRules, scoreThreshold, List.of(".py"), List.of());
    }

    public ProjectAuditRequest(String directoryPath) {
        this(directoryPath, 3, 0.35, List.of(".py"), List.of());
    }
}
