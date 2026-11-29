package com.assentinel.core.application.exception;

import java.util.UUID;

public class RepositorySynchronizationException extends RuntimeException {
    public RepositorySynchronizationException(UUID projectId, Throwable cause) {
        super("Repository synchronization failed for project " + projectId, cause);
    }
}
