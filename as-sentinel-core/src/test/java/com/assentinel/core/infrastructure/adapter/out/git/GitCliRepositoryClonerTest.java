package com.assentinel.core.infrastructure.adapter.out.git;

import com.assentinel.core.domain.model.RepositorySource;
import com.assentinel.core.domain.model.RepositorySourceStatus;
import com.assentinel.core.infrastructure.config.RepositoryWorkspaceProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GitCliRepositoryClonerTest {

    private static final Duration GIT_TIMEOUT = Duration.ofSeconds(20);
    private static final String FIRST_REMOTE = "https://github.com/example/first.git";
    private static final String SECOND_REMOTE = "https://github.com/example/second.git";

    @TempDir
    Path tempDirectory;

    @Test
    void clonesIntoAProjectScopedWorkspace() {
        List<List<String>> commands = new ArrayList<>();
        GitCommandExecutor executor = (command, workingDirectory, timeout) -> {
            commands.add(command);
            if (command.contains("clone")) {
                createGitDirectory(Path.of(command.getLast()));
            }
            return "";
        };
        GitCliRepositoryCloner cloner = createCloner(executor);
        RepositorySource source = repositorySource();

        Path workspace = cloner.prepareWorkspace(source);

        assertThat(workspace).isEqualTo(tempDirectory.resolve(source.projectId().toString()));
        assertThat(workspace.resolve(".git")).isDirectory();
        assertThat(commands).hasSize(2);
        assertThat(commands.getLast())
                .contains("clone", "--no-recurse-submodules", "--branch", "main")
                .contains("https://github.com/example/project.git");
    }

    @Test
    void reusesAnExistingWorkspaceOnlyWhenItsRemoteAndBranchMatch() {
        List<List<String>> commands = new ArrayList<>();
        GitCommandExecutor executor = (command, workingDirectory, timeout) -> {
            commands.add(command);
            if (command.contains("clone")) {
                createGitDirectory(Path.of(command.getLast()));
                return "";
            }
            if (command.contains("config")) {
                return "https://github.com/example/project.git";
            }
            if (command.contains("branch")) {
                return "main";
            }
            return "";
        };
        GitCliRepositoryCloner cloner = createCloner(executor);
        RepositorySource source = repositorySource();

        Path firstWorkspace = cloner.prepareWorkspace(source);
        Path secondWorkspace = cloner.prepareWorkspace(source);

        assertThat(secondWorkspace).isEqualTo(firstWorkspace);
        assertThat(commands.stream().filter(command -> command.contains("clone"))).hasSize(1);
    }

    @Test
    void rejectsNonHttpsAndUnapprovedHostsBeforeRunningGit() {
        List<List<String>> commands = new ArrayList<>();
        GitCliRepositoryCloner cloner = createCloner((command, workingDirectory, timeout) -> {
            commands.add(command);
            return "";
        });

        assertThatThrownBy(() -> cloner.prepareWorkspace(
                repositorySource("http://github.com/example/project.git")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HTTPS");
        assertThatThrownBy(() -> cloner.prepareWorkspace(
                repositorySource("https://example.com/project.git")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("allowed public Git host");

        assertThat(commands).isEmpty();
        assertThat(tempDirectory).isEmptyDirectory();
    }

    @Test
    void clonesARealLocalRepositoryAndChecksOutTheRequestedBranch() throws IOException {
        Path repository = createLocalRepository("source", "local repository contents");
        Path workspaceRoot = tempDirectory.resolve("workspaces");
        UUID projectId = UUID.randomUUID();
        GitCliRepositoryCloner cloner = createCloner(
                localRemoteExecutor(Map.of(FIRST_REMOTE, repository)),
                workspaceRoot);

        Path workspace = cloner.prepareWorkspace(repositorySource(
                projectId,
                FIRST_REMOTE,
                "main"));

        assertThat(Files.readString(workspace.resolve("README.md")))
                .isEqualTo("local repository contents");
        assertThat(runGit(List.of(
                "git", "-C", workspace.toString(), "branch", "--show-current"), workspaceRoot))
                .isEqualTo("main");
    }

    @Test
    void pullsNewCommitsIntoAnExistingWorkspace() throws IOException {
        Path repository = createLocalRepository("source", "initial contents");
        Path workspaceRoot = tempDirectory.resolve("workspaces");
        UUID projectId = UUID.randomUUID();
        GitCliRepositoryCloner cloner = createCloner(
                localRemoteExecutor(Map.of(FIRST_REMOTE, repository)),
                workspaceRoot);
        RepositorySource source = repositorySource(projectId, FIRST_REMOTE, "main");
        Path workspace = cloner.prepareWorkspace(source);

        Files.writeString(repository.resolve("README.md"), "updated contents");
        runGit(List.of(
                "git", "-C", repository.toString(), "add", "--", "README.md"), tempDirectory);
        runGit(List.of(
                "git", "-C", repository.toString(), "commit", "-m", "Update contents"),
                tempDirectory);

        assertThat(cloner.prepareWorkspace(source)).isEqualTo(workspace);
        assertThat(Files.readString(workspace.resolve("README.md"))).isEqualTo("updated contents");
    }

    @Test
    void removesTemporaryWorkspaceWhenRequestedBranchDoesNotExist() throws IOException {
        Path repository = createLocalRepository("source", "default branch only");
        Path workspaceRoot = tempDirectory.resolve("workspaces");
        GitCliRepositoryCloner cloner = createCloner(
                localRemoteExecutor(Map.of(FIRST_REMOTE, repository)),
                workspaceRoot);

        assertThatThrownBy(() -> cloner.prepareWorkspace(repositorySource(
                UUID.randomUUID(),
                FIRST_REMOTE,
                "branch-that-does-not-exist")))
                .isInstanceOf(GitCommandException.class)
                .hasMessageContaining("Remote branch");

        assertThat(workspaceRoot).isEmptyDirectory();
    }

    @Test
    void failedPullPreservesTheExistingWorkspace() throws IOException {
        Path repository = createLocalRepository("source", "valid workspace contents");
        Path workspaceRoot = tempDirectory.resolve("workspaces");
        UUID projectId = UUID.randomUUID();
        GitCliRepositoryCloner cloner = createCloner(
                localRemoteExecutor(Map.of(FIRST_REMOTE, repository)),
                workspaceRoot);
        RepositorySource source = repositorySource(projectId, FIRST_REMOTE, "main");
        Path workspace = cloner.prepareWorkspace(source);
        runGit(List.of(
                "git", "-C", repository.toString(), "checkout", "-b", "replacement"),
                tempDirectory);
        runGit(List.of(
                "git", "-C", repository.toString(), "branch", "-D", "main"), tempDirectory);

        assertThatThrownBy(() -> cloner.prepareWorkspace(source))
                .isInstanceOf(GitCommandException.class);

        assertThat(Files.readString(workspace.resolve("README.md")))
                .isEqualTo("valid workspace contents");
        assertThat(runGit(List.of(
                "git", "-C", workspace.toString(), "branch", "--show-current"), workspaceRoot))
                .isEqualTo("main");
    }

    @Test
    void failedPreparationForAnotherRemotePreservesTheExistingWorkspace() throws IOException {
        Path firstRepository = createLocalRepository("first-source", "first repository");
        Path secondRepository = createLocalRepository("second-source", "second repository");
        Path workspaceRoot = tempDirectory.resolve("workspaces");
        UUID projectId = UUID.randomUUID();
        GitCliRepositoryCloner cloner = createCloner(
                localRemoteExecutor(Map.of(
                        FIRST_REMOTE, firstRepository,
                        SECOND_REMOTE, secondRepository)),
                workspaceRoot);
        Path workspace = cloner.prepareWorkspace(repositorySource(
                projectId,
                FIRST_REMOTE,
                "main"));

        assertThatThrownBy(() -> cloner.prepareWorkspace(repositorySource(
                projectId,
                SECOND_REMOTE,
                "main")))
                .isInstanceOf(GitCommandException.class)
                .hasMessageContaining("does not match");

        assertThat(Files.readString(workspace.resolve("README.md")))
                .isEqualTo("first repository");
        assertThat(runGit(List.of(
                "git", "-C", workspace.toString(), "config", "--get", "remote.origin.url"),
                workspaceRoot))
                .isEqualTo(FIRST_REMOTE);
    }

    private GitCliRepositoryCloner createCloner(GitCommandExecutor executor) {
        return createCloner(executor, tempDirectory);
    }

    private GitCliRepositoryCloner createCloner(
            GitCommandExecutor executor,
            Path workspaceRoot) {
        return new GitCliRepositoryCloner(
                executor,
                new RepositoryWorkspaceProperties(
                        workspaceRoot,
                        List.of("github.com"),
                        GIT_TIMEOUT));
    }

    private GitCommandExecutor localRemoteExecutor(Map<String, Path> localRepositories) {
        ProcessGitCommandExecutor processExecutor = new ProcessGitCommandExecutor();
        return (command, workingDirectory, timeout) -> {
            if (command.contains("clone")) {
                String remote = findRemote(command, localRepositories);
                List<String> localCommand = new ArrayList<>(command);
                localCommand.set(
                        localCommand.indexOf(remote),
                        localRepositories.get(remote).toString());
                String output = processExecutor.execute(localCommand, workingDirectory, timeout);
                processExecutor.execute(
                        List.of(
                                "git",
                                "-C",
                                command.getLast(),
                                "remote",
                                "set-url",
                                "origin",
                                remote),
                        workingDirectory,
                        timeout);
                return output;
            }

            if (command.contains("pull")) {
                Path workspace = Path.of(command.get(command.indexOf("-C") + 1));
                String remote = processExecutor.execute(
                        List.of(
                                "git",
                                "-C",
                                workspace.toString(),
                                "config",
                                "--get",
                                "remote.origin.url"),
                        workingDirectory,
                        timeout).trim();
                Path localRepository = localRepositories.get(remote);
                if (localRepository == null) {
                    throw new IllegalArgumentException(
                            "No local test repository is mapped to the Git remote");
                }
                processExecutor.execute(
                        List.of(
                                "git",
                                "-C",
                                workspace.toString(),
                                "remote",
                                "set-url",
                                "origin",
                                localRepository.toString()),
                        workingDirectory,
                        timeout);
                try {
                    return processExecutor.execute(command, workingDirectory, timeout);
                } finally {
                    processExecutor.execute(
                            List.of(
                                    "git",
                                    "-C",
                                    workspace.toString(),
                                    "remote",
                                    "set-url",
                                    "origin",
                                    remote),
                            workingDirectory,
                            timeout);
                }
            }

            return processExecutor.execute(command, workingDirectory, timeout);
        };
    }

    private String findRemote(List<String> command, Map<String, Path> localRepositories) {
        return localRepositories.keySet().stream()
                .filter(command::contains)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No local test repository is mapped to the Git remote"));
    }

    private Path createLocalRepository(String directoryName, String contents) throws IOException {
        Path repository = Files.createDirectory(tempDirectory.resolve(directoryName));
        runGit(List.of("git", "init", repository.toString()), tempDirectory);
        runGit(List.of(
                "git", "-C", repository.toString(), "config", "user.name", "AS Sentinel Tests"),
                tempDirectory);
        runGit(List.of(
                "git", "-C", repository.toString(), "config", "user.email",
                "tests@example.invalid"), tempDirectory);
        Files.writeString(repository.resolve("README.md"), contents);
        runGit(List.of("git", "-C", repository.toString(), "add", "--", "README.md"), tempDirectory);
        runGit(List.of(
                "git", "-C", repository.toString(), "commit", "-m", "Initial commit"), tempDirectory);
        runGit(List.of("git", "-C", repository.toString(), "branch", "-M", "main"), tempDirectory);
        return repository;
    }

    private String runGit(List<String> command, Path workingDirectory) {
        return new ProcessGitCommandExecutor()
                .execute(command, workingDirectory, GIT_TIMEOUT)
                .trim();
    }

    private RepositorySource repositorySource() {
        return repositorySource("https://github.com/example/project.git");
    }

    private RepositorySource repositorySource(String url) {
        return repositorySource(UUID.randomUUID(), url, "main");
    }

    private RepositorySource repositorySource(UUID projectId, String url, String branch) {
        return new RepositorySource(
                UUID.randomUUID(),
                projectId,
                url,
                branch,
                null,
                RepositorySourceStatus.CONFIGURED,
                Instant.now());
    }

    private void createGitDirectory(Path workspace) {
        try {
            Files.createDirectories(workspace.resolve(".git"));
        } catch (IOException exception) {
            throw new GitCommandException("Test could not create repository directory", exception);
        }
    }
}
