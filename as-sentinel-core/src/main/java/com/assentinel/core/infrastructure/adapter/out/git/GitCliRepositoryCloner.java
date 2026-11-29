package com.assentinel.core.infrastructure.adapter.out.git;

import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.port.out.GitRepositoryCloner;
import com.assentinel.core.infrastructure.config.RepositoryWorkspaceProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

@Component
public class GitCliRepositoryCloner implements GitRepositoryCloner {

    private final GitCommandExecutor commandExecutor;
    private final RepositoryWorkspaceProperties properties;

    public GitCliRepositoryCloner(
        GitCommandExecutor commandExecutor,
        RepositoryWorkspaceProperties properties
    ) {
        this.commandExecutor = commandExecutor;
        this.properties = properties;
    }

    @Override
    public Path prepareWorkspace(RepositorySource source) {
        URI remote = validateRemote(source.repositoryUrl());
        Path workspaceRoot = properties.workspaceRoot();
        Path workspace = workspaceRoot.resolve(source.projectId().toString()).normalize();
        if (!workspace.startsWith(workspaceRoot)) {
            throw new IllegalArgumentException("Repository workspace must be inside the configured root");
        }

        try {
            Files.createDirectories(workspaceRoot);
            validateBranch(source.branch(), workspaceRoot);

            if (Files.exists(workspace, LinkOption.NOFOLLOW_LINKS)) {
                return validateExistingWorkspace(workspace, source, remote);
            }

            Path temporaryWorkspace = Files.createTempDirectory(
                    workspaceRoot,
                    source.projectId() + "-");
            try {
                cloneRepository(source, remote, temporaryWorkspace, workspaceRoot);
                moveWorkspace(temporaryWorkspace, workspace);
                return workspace;
            } catch (FileAlreadyExistsException exception) {
                return validateExistingWorkspace(workspace, source, remote);
            } finally {
                deleteWorkspace(temporaryWorkspace);
            }
        } catch (IOException exception) {
            throw new GitCommandException(
                    "Could not prepare repository workspace for project " + source.projectId(),
                    exception);
        }
    }

    private URI validateRemote(String repositoryUrl) {
        URI remote;
        try {
            remote = URI.create(repositoryUrl);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Repository URL is invalid", exception);
        }

        if (!"https".equalsIgnoreCase(remote.getScheme())
                || remote.getHost() == null
                || remote.getUserInfo() != null
                || remote.getPort() != -1 && remote.getPort() != 443
                || remote.getRawQuery() != null
                || remote.getRawFragment() != null
                || !properties.allowedHosts().contains(remote.getHost().toLowerCase())) {
            throw new IllegalArgumentException(
                    "Repository URL must use HTTPS and an allowed public Git host");
        }
        return remote;
    }

    private void validateBranch(String branch, Path workspaceRoot) {
        commandExecutor.execute(
                List.of("git", "check-ref-format", "--branch", branch),
                workspaceRoot,
                properties.commandTimeout());
    }

    private void cloneRepository(
        RepositorySource source,
        URI remote,
        Path temporaryWorkspace,
        Path workspaceRoot
    ) {
        commandExecutor.execute(
                List.of(
                        "git",
                        "-c", "http.followRedirects=false",
                        "-c", "credential.helper=",
                        "-c", "credential.interactive=false",
                        "clone",
                        "--depth", "1",
                        "--single-branch",
                        "--no-recurse-submodules",
                        "--branch", source.branch(),
                        "--",
                        remote.toString(),
                        temporaryWorkspace.toString()),
                workspaceRoot,
                properties.commandTimeout());

        if (!Files.isDirectory(temporaryWorkspace.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new GitCommandException("Git clone completed without creating a repository");
        }
    }

    private Path validateExistingWorkspace(
        Path workspace,
        RepositorySource source,
        URI remote
    ) {
        if (Files.isSymbolicLink(workspace)
                || !Files.isDirectory(workspace, LinkOption.NOFOLLOW_LINKS)
                || !Files.isDirectory(workspace.resolve(".git"), LinkOption.NOFOLLOW_LINKS)) {
            throw new GitCommandException("Workspace path exists but is not a managed Git repository");
        }

        String origin = commandExecutor.execute(
                List.of("git", "-C", workspace.toString(), "config", "--get", "remote.origin.url"),
                properties.workspaceRoot(),
                properties.commandTimeout()).trim();
        String branch = commandExecutor.execute(
                List.of("git", "-C", workspace.toString(), "branch", "--show-current"),
                properties.workspaceRoot(),
                properties.commandTimeout()).trim();

        if (!origin.equals(remote.toString()) || !branch.equals(source.branch())) {
            throw new GitCommandException(
                    "Existing workspace does not match the repository URL and branch");
        }
        updateExistingWorkspace(workspace, source.branch());
        return workspace;
    }

    private void updateExistingWorkspace(Path workspace, String branch) {
        commandExecutor.execute(
                List.of(
                        "git",
                        "-c", "http.followRedirects=false",
                        "-c", "credential.helper=",
                        "-c", "credential.interactive=false",
                        "-C", workspace.toString(),
                        "pull",
                        "--ff-only",
                        "--no-recurse-submodules",
                        "origin",
                        branch),
                properties.workspaceRoot(),
                properties.commandTimeout());
    }

    private void moveWorkspace(Path source, Path target) throws IOException {
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
            Files.move(source, target);
        }
    }

    private void deleteWorkspace(Path workspace) throws IOException {
        if (!Files.exists(workspace, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        try (var paths = Files.walk(workspace)) {
            for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }
}
