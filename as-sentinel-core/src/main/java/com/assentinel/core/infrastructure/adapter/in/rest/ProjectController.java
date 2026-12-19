package com.assentinel.core.infrastructure.adapter.in.rest;

import com.assentinel.core.application.port.in.ProjectUseCase;
import com.assentinel.core.application.port.in.RunProjectAuditUseCase;
import com.assentinel.core.application.port.in.RepositorySourceUseCase;
import com.assentinel.core.application.port.in.ScanConfigUseCase;
import com.assentinel.core.application.port.in.SynchronizeRepositorySourceUseCase;
import com.assentinel.core.domain.model.AuditRequest;
import com.assentinel.core.domain.model.AuditRun;
import com.assentinel.core.domain.model.Project;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.AuditProjectRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.CreateProjectRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.ConfigureRepositorySourceRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.UpdateRepositorySourceStatusRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.ConfigureScanConfigRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.ProjectMemberRequest;
import com.assentinel.core.infrastructure.adapter.in.rest.dto.ProjectMemberResponse;
import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.ScanConfig;
import com.assentinel.core.infrastructure.security.ProjectAccessService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/projects")
public class ProjectController {

    private final ProjectUseCase projectUseCase;
    private final RunProjectAuditUseCase runProjectAuditUseCase;
    private final RepositorySourceUseCase repositorySourceUseCase;
    private final ScanConfigUseCase scanConfigUseCase;
    private final SynchronizeRepositorySourceUseCase synchronizeRepositorySourceUseCase;
    private final ProjectAccessService projectAccessService;

    public ProjectController(
        ProjectUseCase projectUseCase,
        RunProjectAuditUseCase runProjectAuditUseCase,
        RepositorySourceUseCase repositorySourceUseCase,
        ScanConfigUseCase scanConfigUseCase,
        SynchronizeRepositorySourceUseCase synchronizeRepositorySourceUseCase,
        ProjectAccessService projectAccessService
    ) {
        this.projectUseCase = projectUseCase;
        this.runProjectAuditUseCase = runProjectAuditUseCase;
        this.repositorySourceUseCase = repositorySourceUseCase;
        this.scanConfigUseCase = scanConfigUseCase;
        this.synchronizeRepositorySourceUseCase = synchronizeRepositorySourceUseCase;
        this.projectAccessService = projectAccessService;
    }

    @PostMapping
    @Transactional
    public ResponseEntity<Project> create(
        @Valid @RequestBody CreateProjectRequest request,
        Authentication authentication
    ) {
        Project project = projectUseCase.create(request.name(), request.repositoryUrl());
        projectAccessService.addInitialOwner(project.id(), authentication);
        return ResponseEntity.status(HttpStatus.CREATED).body(project);
    }

    @GetMapping
    public List<Project> findAll(Authentication authentication) {
        return projectAccessService.filterReadable(projectUseCase.findAll(), authentication);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Project> findById(@PathVariable UUID id, Authentication authentication) {
        return projectUseCase.findById(id)
                .map(project -> {
                    projectAccessService.requireRead(id, authentication);
                    return ResponseEntity.ok(project);
                })
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication authentication) {
        projectAccessService.requireOwner(id, authentication);
        projectUseCase.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/audits")
    public ResponseEntity<AuditRun> runAudit(
        @PathVariable UUID id,
        @Valid @RequestBody AuditProjectRequest request,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        AuditRequest auditRequest = new AuditRequest(
                request.directoryPath(),
                request.topKRules() == null ? 3 : request.topKRules(),
                request.scoreThreshold() == null ? 0.35 : request.scoreThreshold(),
                request.extensions(),
                request.exclusions());

        AuditRun auditRun = runProjectAuditUseCase.execute(id, auditRequest);
        return ResponseEntity.status(HttpStatus.CREATED).body(auditRun);
    }

    @PostMapping("/{id}/audits/configured")
    public ResponseEntity<AuditRun> runConfiguredAudit(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        AuditRun auditRun = runProjectAuditUseCase.executeWithConfiguration(id);
        return ResponseEntity.status(HttpStatus.CREATED).body(auditRun);
    }

    @GetMapping("/{id}/audits")
    public List<AuditRun> findAudits(@PathVariable UUID id, Authentication authentication) {
        projectAccessService.requireRead(id, authentication);
        return runProjectAuditUseCase.findByProjectId(id);
    }

    @GetMapping("/{id}/audits/{auditId}")
    public AuditRun findAudit(
        @PathVariable UUID id,
        @PathVariable UUID auditId,
        Authentication authentication
    ) {
        projectAccessService.requireRead(id, authentication);
        return runProjectAuditUseCase.findByProjectAndId(id, auditId);
    }

    @PutMapping("/{id}/repository-source")
    public RepositorySource configureRepositorySource(
        @PathVariable UUID id,
        @Valid @RequestBody ConfigureRepositorySourceRequest request,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        return repositorySourceUseCase.configure(
                id,
                request.repositoryUrl(),
                request.branch(),
                request.localDirectory());
    }

    @GetMapping("/{id}/repository-source")
    public ResponseEntity<RepositorySource> findRepositorySource(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireRead(id, authentication);
        return repositorySourceUseCase.findByProjectId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @PatchMapping("/{id}/repository-source/status")
    public RepositorySource updateRepositorySourceStatus(
        @PathVariable UUID id,
        @Valid @RequestBody UpdateRepositorySourceStatusRequest request,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        return repositorySourceUseCase.updateStatus(id, request.status());
    }

    @DeleteMapping("/{id}/repository-source")
    public ResponseEntity<Void> deleteRepositorySource(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        repositorySourceUseCase.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/repository-source/sync")
    public RepositorySource synchronizeRepositorySource(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        return synchronizeRepositorySourceUseCase.synchronize(id);
    }

    @PutMapping("/{id}/scan-config")
    public ScanConfig configureScanConfig(
        @PathVariable UUID id,
        @Valid @RequestBody ConfigureScanConfigRequest request,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        return scanConfigUseCase.configure(
                id,
                request.extensions(),
                request.exclusions(),
                request.topKRules(),
                request.scoreThreshold());
    }

    @GetMapping("/{id}/scan-config")
    public ResponseEntity<ScanConfig> findScanConfig(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireRead(id, authentication);
        return scanConfigUseCase.findByProjectId(id)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}/scan-config")
    public ResponseEntity<Void> deleteScanConfig(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        projectAccessService.requireEdit(id, authentication);
        scanConfigUseCase.delete(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/members")
    public List<ProjectMemberResponse> findMembers(
        @PathVariable UUID id,
        Authentication authentication
    ) {
        return projectAccessService.listMembers(id, authentication);
    }

    @PostMapping("/{id}/members")
    public ResponseEntity<ProjectMemberResponse> addMember(
        @PathVariable UUID id,
        @Valid @RequestBody ProjectMemberRequest request,
        Authentication authentication
    ) {
        ProjectMemberResponse member = projectAccessService.addMember(
                id,
                request.username(),
                request.role(),
                authentication);
        return ResponseEntity.status(HttpStatus.CREATED).body(member);
    }

    @DeleteMapping("/{id}/members/{username}")
    public ResponseEntity<Void> removeMember(
        @PathVariable UUID id,
        @PathVariable String username,
        Authentication authentication
    ) {
        projectAccessService.removeMember(id, username, authentication);
        return ResponseEntity.noContent().build();
    }
}
