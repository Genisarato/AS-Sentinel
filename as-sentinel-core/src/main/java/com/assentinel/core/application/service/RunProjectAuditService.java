package com.assentinel.core.application.service;

import com.assentinel.core.application.exception.ProjectNotFoundException;
import com.assentinel.core.application.port.in.RunProjectAuditUseCase;
import com.assentinel.core.application.port.in.SynchronizeRepositorySourceUseCase;
import com.assentinel.core.domain.model.AuditReport;
import com.assentinel.core.domain.model.AuditRequest;
import com.assentinel.core.domain.model.AuditRun;
import com.assentinel.core.domain.port.out.ArchitectureRulesPort;
import com.assentinel.core.domain.port.out.AuditRunRepositoryPort;
import com.assentinel.core.domain.port.out.ProjectRepositoryPort;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import com.assentinel.core.application.exception.AuditRunNotFoundException;
import com.assentinel.core.application.exception.RepositoryScanConfigurationException;
import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.ScanConfig;
import com.assentinel.core.domain.port.out.ScanConfigRepositoryPort;

@Service
public class RunProjectAuditService implements RunProjectAuditUseCase {

    private final ProjectRepositoryPort projectRepositoryPort;
    private final ArchitectureRulesPort architectureRulesPort;
    private final AuditRunRepositoryPort auditRunRepositoryPort;
    private final ScanConfigRepositoryPort scanConfigRepositoryPort;
    private final SynchronizeRepositorySourceUseCase synchronizeRepositorySourceUseCase;

    public RunProjectAuditService(
        ProjectRepositoryPort projectRepositoryPort,
        ArchitectureRulesPort architectureRulesPort,
        AuditRunRepositoryPort auditRunRepositoryPort,
        ScanConfigRepositoryPort scanConfigRepositoryPort,
        SynchronizeRepositorySourceUseCase synchronizeRepositorySourceUseCase
    ) {
        this.projectRepositoryPort = projectRepositoryPort;
        this.architectureRulesPort = architectureRulesPort;
        this.auditRunRepositoryPort = auditRunRepositoryPort;
        this.scanConfigRepositoryPort = scanConfigRepositoryPort;
        this.synchronizeRepositorySourceUseCase = synchronizeRepositorySourceUseCase;
    }

    @Override
    public AuditRun execute(UUID projectId, AuditRequest request) {
        projectRepositoryPort.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        AuditReport report = architectureRulesPort.auditProject(request);
        AuditRun auditRun = new AuditRun(
                UUID.randomUUID(),
                projectId,
                Instant.now(),
                report);

        return auditRunRepositoryPort.save(auditRun);
    }

    @Override
    public AuditRun executeWithConfiguration(UUID projectId) {
        projectRepositoryPort.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        ScanConfig config = scanConfigRepositoryPort.findByProjectId(projectId)
                .orElseThrow(() -> new RepositoryScanConfigurationException(
                        projectId, "scan config is missing"));
        RepositorySource source = synchronizeRepositorySourceUseCase.synchronize(projectId);

        AuditRequest request = new AuditRequest(
                source.localDirectory(),
                config.topKRules(),
                config.scoreThreshold(),
                config.extensions(),
                config.exclusions());
        AuditReport report = architectureRulesPort.auditProject(request);
        AuditRun auditRun = new AuditRun(
                UUID.randomUUID(),
                projectId,
                Instant.now(),
                report);
        return auditRunRepositoryPort.save(auditRun);
    }

    @Override
    public List<AuditRun> findByProjectId(UUID projectId) {
        projectRepositoryPort.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        return auditRunRepositoryPort.findByProjectId(projectId);
    }

    @Override
    public AuditRun findByProjectAndId(UUID projectId, UUID auditId) {
        projectRepositoryPort.findById(projectId)
                .orElseThrow(() -> new ProjectNotFoundException(projectId));

        return auditRunRepositoryPort.findById(auditId)
                .filter(auditRun -> auditRun.projectId().equals(projectId))
                .orElseThrow(() -> new AuditRunNotFoundException(projectId, auditId));
    }
}
