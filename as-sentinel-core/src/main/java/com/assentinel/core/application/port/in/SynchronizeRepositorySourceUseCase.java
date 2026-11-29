package com.assentinel.core.application.port.in;

import com.assentinel.core.domain.model.RepositorySource;

import java.util.UUID;

public interface SynchronizeRepositorySourceUseCase {
    RepositorySource synchronize(UUID projectId);
}
