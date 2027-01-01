package com.assentinel.core.infrastructure.adapter.out.ai.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record FileAnalysisError(
    @JsonProperty("file_path") String filePath,
    String message
) {}
