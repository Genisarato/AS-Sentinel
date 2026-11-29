package com.assentinel.core.domain.model;

import java.util.List;

public record AuditRequest(
    String directoryPath,
    int topKRules,
    double scoreThreshold,
    List<String> extensions,
    List<String> exclusions
) {
    public AuditRequest {
        if (directoryPath == null || directoryPath.isBlank()) {
            throw new IllegalArgumentException("Directory path must not be blank");
        }
        if (topKRules < 1 || topKRules > 10) {
            throw new IllegalArgumentException("topKRules must be between 1 and 10");
        }
        if (scoreThreshold < 0.0 || scoreThreshold > 1.0) {
            throw new IllegalArgumentException("scoreThreshold must be between 0.0 and 1.0");
        }
        extensions = extensions == null || extensions.isEmpty()
                ? List.of(".py")
                : extensions.stream()
                        .map(AuditRequest::normalizeExtension)
                        .toList();
        if (extensions.stream().anyMatch(extension -> !extension.equals(".py"))) {
            throw new IllegalArgumentException("The project scanner currently supports only .py files");
        }
        exclusions = exclusions == null ? List.of() : List.copyOf(exclusions);
    }

    public AuditRequest(
        String directoryPath,
        int topKRules,
        double scoreThreshold
    ) {
        this(directoryPath, topKRules, scoreThreshold, List.of(".py"), List.of());
    }

    public AuditRequest(String directoryPath) {
        this(directoryPath, 3, 0.35, List.of(".py"), List.of());
    }

    private static String normalizeExtension(String extension) {
        if (extension == null || extension.isBlank()) {
            throw new IllegalArgumentException("File extensions must not be blank");
        }
        String normalized = extension.trim().toLowerCase();
        return normalized.startsWith(".") ? normalized : "." + normalized;
    }
}
