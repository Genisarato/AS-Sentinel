package com.assentinel.core.application.service;

import com.assentinel.core.application.exception.ProjectNotFoundException;
import com.assentinel.core.application.exception.RepositoryScanConfigurationException;
import com.assentinel.core.application.exception.RepositorySynchronizationException;
import com.assentinel.core.domain.model.Project;
import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.RepositorySourceStatus;
import com.assentinel.core.domain.port.out.GitRepositoryCloner;
import com.assentinel.core.domain.port.out.ProjectRepositoryPort;
import com.assentinel.core.domain.port.out.RepositorySourceRepositoryPort;
import com.assentinel.core.infrastructure.adapter.out.git.GitCommandException;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class SynchronizeRepositorySourceServiceTest {

    private final ProjectRepositoryPort projectRepository = mock(ProjectRepositoryPort.class);
    private final RepositorySourceRepositoryPort sourceRepository =
            mock(RepositorySourceRepositoryPort.class);
    private final GitRepositoryCloner gitRepositoryCloner = mock(GitRepositoryCloner.class);
    private final SynchronizeRepositorySourceService service =
            new SynchronizeRepositorySourceService(
                    projectRepository,
                    sourceRepository,
                    gitRepositoryCloner);

    @Test
    void preparesWorkspaceAndPersistsClonedSource() {
        UUID projectId = UUID.randomUUID();
        RepositorySource source = source(projectId, null, RepositorySourceStatus.CONFIGURED);
        Path workspace = Path.of("workspace", projectId.toString());
        given(projectRepository.findById(projectId))
                .willReturn(Optional.of(project(projectId)));
        given(sourceRepository.findByProjectId(projectId)).willReturn(Optional.of(source));
        given(gitRepositoryCloner.prepareWorkspace(source)).willReturn(workspace);
        given(sourceRepository.save(any(RepositorySource.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        RepositorySource synchronizedSource = service.synchronize(projectId);

        assertThat(synchronizedSource.localDirectory()).isEqualTo(workspace.toString());
        assertThat(synchronizedSource.status()).isEqualTo(RepositorySourceStatus.CLONED);
        verify(sourceRepository).save(synchronizedSource);
    }

    @Test
    void marksSourceAsErrorAndPreservesPreviousDirectoryWhenGitFails() {
        UUID projectId = UUID.randomUUID();
        RepositorySource source = source(
                projectId,
                "/workspace/previous",
                RepositorySourceStatus.CLONED);
        GitCommandException gitFailure = new GitCommandException("Git pull failed");
        given(projectRepository.findById(projectId))
                .willReturn(Optional.of(project(projectId)));
        given(sourceRepository.findByProjectId(projectId)).willReturn(Optional.of(source));
        given(gitRepositoryCloner.prepareWorkspace(source)).willThrow(gitFailure);
        given(sourceRepository.save(any(RepositorySource.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> service.synchronize(projectId))
                .isInstanceOf(RepositorySynchronizationException.class)
                .hasCause(gitFailure);

        org.mockito.ArgumentCaptor<RepositorySource> savedSource =
                org.mockito.ArgumentCaptor.forClass(RepositorySource.class);
        verify(sourceRepository).save(savedSource.capture());
        assertThat(savedSource.getValue().status()).isEqualTo(RepositorySourceStatus.ERROR);
        assertThat(savedSource.getValue().localDirectory()).isEqualTo("/workspace/previous");
    }

    @Test
    void rejectsSynchronizationWhenProjectDoesNotExist() {
        UUID projectId = UUID.randomUUID();
        given(projectRepository.findById(projectId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.synchronize(projectId))
                .isInstanceOf(ProjectNotFoundException.class);
        verify(sourceRepository, never()).findByProjectId(projectId);
        verify(gitRepositoryCloner, never()).prepareWorkspace(any(RepositorySource.class));
    }

    @Test
    void rejectsSynchronizationWhenRepositorySourceIsMissing() {
        UUID projectId = UUID.randomUUID();
        given(projectRepository.findById(projectId))
                .willReturn(Optional.of(project(projectId)));
        given(sourceRepository.findByProjectId(projectId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.synchronize(projectId))
                .isInstanceOf(RepositoryScanConfigurationException.class);
        verify(gitRepositoryCloner, never()).prepareWorkspace(any(RepositorySource.class));
    }

    @Test
    void marksSourceAsErrorWhenRemoteUrlIsRejected() {
        UUID projectId = UUID.randomUUID();
        RepositorySource source = source(
                projectId,
                null,
                RepositorySourceStatus.CONFIGURED);
        IllegalArgumentException invalidRemote =
                new IllegalArgumentException("Repository URL must use HTTPS");
        given(projectRepository.findById(projectId))
                .willReturn(Optional.of(project(projectId)));
        given(sourceRepository.findByProjectId(projectId)).willReturn(Optional.of(source));
        given(gitRepositoryCloner.prepareWorkspace(source)).willThrow(invalidRemote);
        given(sourceRepository.save(any(RepositorySource.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> service.synchronize(projectId))
                .isSameAs(invalidRemote);

        org.mockito.ArgumentCaptor<RepositorySource> savedSource =
                org.mockito.ArgumentCaptor.forClass(RepositorySource.class);
        verify(sourceRepository).save(savedSource.capture());
        assertThat(savedSource.getValue().status()).isEqualTo(RepositorySourceStatus.ERROR);
    }

    private Project project(UUID projectId) {
        return new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
    }

    private RepositorySource source(
        UUID projectId,
        String localDirectory,
        RepositorySourceStatus status
    ) {
        return new RepositorySource(
                UUID.randomUUID(),
                projectId,
                "https://github.com/example/as-sentinel",
                "main",
                localDirectory,
                status,
                Instant.now());
    }
}
