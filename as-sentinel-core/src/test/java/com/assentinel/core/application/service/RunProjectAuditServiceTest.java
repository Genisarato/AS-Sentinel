package com.assentinel.core.application.service;

import com.assentinel.core.application.exception.ProjectNotFoundException;
import com.assentinel.core.application.exception.RepositorySynchronizationException;
import com.assentinel.core.application.port.in.SynchronizeRepositorySourceUseCase;
import com.assentinel.core.domain.model.AuditReport;
import com.assentinel.core.domain.model.AuditRequest;
import com.assentinel.core.domain.model.AuditRun;
import com.assentinel.core.domain.model.Project;
import com.assentinel.core.domain.port.out.ArchitectureRulesPort;
import com.assentinel.core.domain.port.out.AuditRunRepositoryPort;
import com.assentinel.core.domain.port.out.ProjectRepositoryPort;
import com.assentinel.core.domain.port.out.ScanConfigRepositoryPort;
import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.RepositorySourceStatus;
import com.assentinel.core.domain.model.ScanConfig;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.inOrder;
import com.assentinel.core.application.exception.AuditRunNotFoundException;

class RunProjectAuditServiceTest {

    private final ProjectRepositoryPort projectRepository = mock(ProjectRepositoryPort.class);
    private final ArchitectureRulesPort architectureRules = mock(ArchitectureRulesPort.class);
    private final AuditRunRepositoryPort auditRunRepository = mock(AuditRunRepositoryPort.class);
    private final ScanConfigRepositoryPort scanConfigRepository =
            mock(ScanConfigRepositoryPort.class);
    private final SynchronizeRepositorySourceUseCase synchronizeRepositorySourceUseCase =
            mock(SynchronizeRepositorySourceUseCase.class);
    private final RunProjectAuditService service = new RunProjectAuditService(
            projectRepository,
            architectureRules,
            auditRunRepository,
            scanConfigRepository,
            synchronizeRepositorySourceUseCase);

    @Test
    void runsAndPersistsAuditForExistingProject() {
        UUID projectId = UUID.randomUUID();
        AuditRequest request = new AuditRequest("/workspace/project");
        Project project = new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
        AuditReport report = new AuditReport(
                "/workspace/project",
                1,
                0,
                true,
                List.of());

        given(projectRepository.findById(projectId)).willReturn(Optional.of(project));
        given(architectureRules.auditProject(request)).willReturn(report);
        given(auditRunRepository.save(any(AuditRun.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        AuditRun result = service.execute(projectId, request);

        assertThat(result.projectId()).isEqualTo(projectId);
        assertThat(result.report()).isSameAs(report);
        verify(auditRunRepository).save(any(AuditRun.class));
    }

    @Test
    void rejectsAuditWhenProjectDoesNotExist() {
        UUID projectId = UUID.randomUUID();
        AuditRequest request = new AuditRequest("/workspace/project");
        given(projectRepository.findById(projectId)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.execute(projectId, request))
                .isInstanceOf(ProjectNotFoundException.class);

        verify(architectureRules, never()).auditProject(any(AuditRequest.class));
        verify(auditRunRepository, never()).save(any(AuditRun.class));
    }

    @Test
    void listsAuditsOnlyForExistingProject() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
        given(projectRepository.findById(projectId)).willReturn(Optional.of(project));
        given(auditRunRepository.findByProjectId(projectId)).willReturn(List.of());

        assertThat(service.findByProjectId(projectId)).isEmpty();
        verify(auditRunRepository).findByProjectId(projectId);
    }

    @Test
    void rejectsAuditRunThatBelongsToAnotherProject() {
        UUID projectId = UUID.randomUUID();
        UUID auditId = UUID.randomUUID();
        UUID otherProjectId = UUID.randomUUID();
        Project project = new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
        AuditRun auditRun = new AuditRun(
                auditId,
                otherProjectId,
                Instant.now(),
                new AuditReport("/workspace/project", 0, 0, true, List.of()));

        given(projectRepository.findById(projectId)).willReturn(Optional.of(project));
        given(auditRunRepository.findById(auditId)).willReturn(Optional.of(auditRun));

        assertThatThrownBy(() -> service.findByProjectAndId(projectId, auditId))
                .isInstanceOf(AuditRunNotFoundException.class);
    }

    @Test
    void runsAuditFromPersistedRepositorySourceAndScanConfig() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
        RepositorySource source = new RepositorySource(
                UUID.randomUUID(),
                projectId,
                "https://github.com/example/as-sentinel",
                "main",
                "/workspace/as-sentinel",
                RepositorySourceStatus.CLONED,
                Instant.now());
        ScanConfig config = new ScanConfig(
                UUID.randomUUID(),
                projectId,
                List.of(".py"),
                List.of("target"),
                5,
                0.45,
                Instant.now());
        AuditReport report = new AuditReport(
                "/workspace/as-sentinel",
                1,
                0,
                true,
                List.of());

        given(projectRepository.findById(projectId)).willReturn(Optional.of(project));
        given(scanConfigRepository.findByProjectId(projectId)).willReturn(Optional.of(config));
        given(synchronizeRepositorySourceUseCase.synchronize(projectId)).willReturn(source);
        given(architectureRules.auditProject(
                org.mockito.ArgumentMatchers.argThat(request ->
                        request.directoryPath().equals("/workspace/as-sentinel")
                                && request.topKRules() == 5
                                && request.scoreThreshold() == 0.45
                                && request.extensions().equals(List.of(".py"))
                                && request.exclusions().equals(List.of("target")))))
                .willReturn(report);
        given(auditRunRepository.save(any(AuditRun.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        AuditRun result = service.executeWithConfiguration(projectId);

        assertThat(result.projectId()).isEqualTo(projectId);
        assertThat(result.report()).isSameAs(report);
        verify(auditRunRepository).save(any(AuditRun.class));
        var callOrder = inOrder(synchronizeRepositorySourceUseCase, architectureRules);
        callOrder.verify(synchronizeRepositorySourceUseCase).synchronize(projectId);
        callOrder.verify(architectureRules).auditProject(any(AuditRequest.class));
    }

    @Test
    void doesNotRunConfiguredAuditWhenRepositorySynchronizationFails() {
        UUID projectId = UUID.randomUUID();
        Project project = new Project(
                projectId,
                "AS-Sentinel",
                "https://github.com/example/as-sentinel",
                Instant.now());
        ScanConfig config = new ScanConfig(
                UUID.randomUUID(),
                projectId,
                List.of(".py"),
                List.of(),
                3,
                0.35,
                Instant.now());

        given(projectRepository.findById(projectId)).willReturn(Optional.of(project));
        given(scanConfigRepository.findByProjectId(projectId)).willReturn(Optional.of(config));
        given(synchronizeRepositorySourceUseCase.synchronize(projectId))
                .willThrow(new RepositorySynchronizationException(
                        projectId,
                        new IllegalStateException("Git pull failed")));

        assertThatThrownBy(() -> service.executeWithConfiguration(projectId))
                .isInstanceOf(RepositorySynchronizationException.class);
        verify(architectureRules, never()).auditProject(any(AuditRequest.class));
        verify(auditRunRepository, never()).save(any(AuditRun.class));
    }
}
