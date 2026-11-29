package com.assentinel.core.infrastructure.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "as-sentinel.repository")
public record RepositoryWorkspaceProperties(
    Path workspaceRoot,
    List<String> allowedHosts,
    Duration commandTimeout
) {
    public RepositoryWorkspaceProperties {
        workspaceRoot = workspaceRoot.toAbsolutePath().normalize();
        allowedHosts = allowedHosts.stream()
                .map(host -> host.toLowerCase().trim())
                .toList();
        if (allowedHosts.isEmpty()) {
            throw new IllegalArgumentException("At least one Git remote host must be allowed");
        }
        if (commandTimeout.isZero() || commandTimeout.isNegative()) {
            throw new IllegalArgumentException("Git command timeout must be positive");
        }
    }
}
