package com.assentinel.core.application.service;

import com.assentinel.core.application.exception.ProjectNotFoundException;
import com.assentinel.core.application.exception.RepositoryScanConfigurationException;
import com.assentinel.core.application.exception.RepositorySynchronizationException;
import com.assentinel.core.application.port.in.SynchronizeRepositorySourceUseCase;
import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.RepositorySourceStatus;
import com.assentinel.core.domain.port.out.GitRepositoryCloner;
import com.assentinel.core.domain.port.out.ProjectRepositoryPort;
import com.assentinel.core.domain.port.out.RepositorySourceRepositoryPort;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

@Service
public class SynchronizeRepositorySourceService implements SynchronizeRepositorySourceUseCase {

    private final ProjectRepositoryPort projectRepositoryPort;
    private final RepositorySourceRepositoryPort repositorySourceRepositoryPort;
    private final GitRepositoryCloner gitRepositoryCloner;

    public SynchronizeRepositorySourceService(
        ProjectRepositoryPort projectRepositoryPort,
        RepositorySourceRepositoryPort repositorySourceRepositoryPort,
        GitRepositoryCloner gitRepositoryCloner
    ) {
        this.projectRepositoryPort = projectRepositoryPort;
        this.repositorySourceRepositoryPort = repositorySourceRepositoryPort;
        this.gitRepositoryCloner = gitRepositoryCloner;
    }

    @Override
    public RepositorySource synchronize(UUID projectId) {
        projectRepositoryPort.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));
        RepositorySource source = repositorySourceRepositoryPort.findByProjectId(projectId)
                .orElseThrow(() -> new RepositoryScanConfigurationException(
                        projectId,
                        "repository source is missing"));

        Path workspace;
        try {
            workspace = gitRepositoryCloner.prepareWorkspace(source);
        } catch (IllegalArgumentException failure) {
            markSynchronizationFailed(source, failure);
            throw failure;
        } catch (RuntimeException failure) {
            markSynchronizationFailed(source, failure);
            throw new RepositorySynchronizationException(projectId, failure);
        }

        try {
            RepositorySource synchronizedSource = copy(
                    source,
                    workspace.toString(),
                    RepositorySourceStatus.CLONED);
            return repositorySourceRepositoryPort.save(synchronizedSource);
        } catch (RuntimeException failure) {
            markSynchronizationFailed(source, failure);
            throw new RepositorySynchronizationException(projectId, failure);
        }
    }

    private void markSynchronizationFailed(RepositorySource source, RuntimeException failure) {
        try {
            repositorySourceRepositoryPort.save(copy(
                    source,
                    source.localDirectory(),
                    RepositorySourceStatus.ERROR));
        } catch (RuntimeException persistenceFailure) {
            failure.addSuppressed(persistenceFailure);
        }
    }

    private RepositorySource copy(
        RepositorySource source,
        String localDirectory,
        RepositorySourceStatus status
    ) {
        return new RepositorySource(
                source.id(),
                source.projectId(),
                source.repositoryUrl(),
                source.branch(),
                localDirectory,
                status,
                Instant.now());
    }
}
