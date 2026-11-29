package com.assentinel.core.infrastructure.adapter.out.git;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

@Component
public class ProcessGitCommandExecutor implements GitCommandExecutor {

    private static final int MAX_OUTPUT_BYTES = 8_192;

    @Override
    public String execute(List<String> command, Path workingDirectory, Duration timeout) {
        Path outputFile = null;
        Throwable executionFailure = null;
        try {
            outputFile = Files.createTempFile("as-sentinel-git-", ".log");
            ProcessBuilder processBuilder = new ProcessBuilder(command)
                    .directory(workingDirectory.toFile())
                    .redirectErrorStream(true)
                    .redirectOutput(outputFile.toFile());
            processBuilder.environment().put("GIT_TERMINAL_PROMPT", "0");
            processBuilder.environment().put("GIT_CONFIG_NOSYSTEM", "1");
            processBuilder.environment().put(
                    "GIT_CONFIG_GLOBAL",
                    System.getProperty("os.name").startsWith("Windows") ? "NUL" : "/dev/null");

            Process process = processBuilder.start();
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor();
                throw new GitCommandException("Git command timed out after " + timeout);
            }

            String output = readOutput(outputFile);
            if (process.exitValue() != 0) {
                throw new GitCommandException("Git command failed: " + output);
            }
            return output;
        } catch (IOException exception) {
            GitCommandException failure =
                    new GitCommandException("Could not execute Git command", exception);
            executionFailure = failure;
            throw failure;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            GitCommandException failure =
                    new GitCommandException("Git command was interrupted", exception);
            executionFailure = failure;
            throw failure;
        } catch (RuntimeException | Error failure) {
            executionFailure = failure;
            throw failure;
        } finally {
            if (outputFile != null) {
                try {
                    Files.deleteIfExists(outputFile);
                } catch (IOException exception) {
                    GitCommandException cleanupFailure = new GitCommandException(
                            "Could not remove Git command output file",
                            exception);
                    if (executionFailure != null) {
                        executionFailure.addSuppressed(cleanupFailure);
                    } else {
                        throw cleanupFailure;
                    }
                }
            }
        }
    }

    private String readOutput(Path outputFile) throws IOException {
        byte[] bytes = Files.readAllBytes(outputFile);
        int length = Math.min(bytes.length, MAX_OUTPUT_BYTES);
        return new String(bytes, 0, length, java.nio.charset.StandardCharsets.UTF_8);
    }
}
