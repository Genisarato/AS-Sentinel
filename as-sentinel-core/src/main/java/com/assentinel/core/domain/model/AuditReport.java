package com.assentinel.core.domain.model;

import java.util.List;

public record AuditReport(
    String directoryPath,
    int totalFilesScanned,
    int totalViolations,
    boolean projectCompliant,
    List<Finding> findings,
    int totalFilesFailed,
    boolean complete
) {
    public AuditReport(
        String directoryPath,
        int totalFilesScanned,
        int totalViolations,
        boolean projectCompliant,
        List<Finding> findings
    ) {
        this(
            directoryPath,
            totalFilesScanned,
            totalViolations,
            projectCompliant,
            findings,
            0,
            true);
    }
}
