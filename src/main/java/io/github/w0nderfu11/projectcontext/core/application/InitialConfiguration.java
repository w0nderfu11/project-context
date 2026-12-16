package io.github.w0nderfu11.projectcontext.core.application;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.CanonicalPaths;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

final class InitialConfiguration {
    private static final Logger log = LoggerFactory.getLogger(InitialConfiguration.class);

    private InitialConfiguration() {
    }

    static void create(Path projects, Path policy) throws IOException {
        ProjectConfiguration configuration = ProjectConfiguration.empty();

        try (StagedFile first = new StagedFile(projects);
                StagedFile second = new StagedFile(policy)) {
            new ProjectConfigurationStore(first.path()).save(configuration);

            PolicyConfigurationStore.forProjectNames(
                    configuration.projects().keySet(), second.path()).save(PolicyConfiguration.empty());

            publish(first, second);
        } catch (IOException | RuntimeException exception) {
            String message = exception.getSuppressed().length == 0
                    ? "Failed to create initial configuration. Check the directory and retry."
                    : "Initial configuration cleanup failed. Check the directory "
                            + "and preserve existing files before retrying.";

            log.error(message, exception);

            throw new IOException(message + " " + projects.getParent(), exception);
        }
    }

    static void publish(StagedFile first, StagedFile second) throws IOException {
        CanonicalPaths.readSafeAttributes(first.path());
        byte[] content = Files.readAllBytes(first.path());

        try (FileChannel original = open(first.path())) {
            first.publish();

            try {
                second.publish();
            } catch (IOException | RuntimeException exception) {
                try {
                    first.rollback(original, content);
                } catch (IOException | RuntimeException cleanupFailure) {
                    exception.addSuppressed(cleanupFailure);
                }

                throw exception;
            }
        }
    }

    static FileChannel open(Path path) throws IOException {
        return FileChannel.open(path, StandardOpenOption.READ, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
    }

    static final class StagedFile implements AutoCloseable {
        private final Path target;
        private final Path path;
        private boolean published;

        StagedFile(Path target) throws IOException {
            this.target = target;
            this.path = Files.createTempFile(
                    CanonicalPaths.resolveDirectory(target.getParent()), ".configuration-", ".tmp");
        }

        Path path() {
            return path;
        }

        void publish() throws IOException {
            CanonicalPaths.resolveDirectory(target.getParent());

            if (!CanonicalPaths.readSafeAttributes(path).isRegularFile()) {
                throw new IOException("Expected a regular configuration file: " + path);
            }

            Files.move(path, target);
            published = true;
        }

        void rollback(FileChannel original, byte[] content) throws IOException {
            CanonicalPaths.resolveDirectory(target.getParent());

            if (!CanonicalPaths.readSafeAttributes(target).isRegularFile()
                    || Files.size(target) != content.length
                    || !Arrays.equals(content, Files.readAllBytes(target))
                    || !refersToOriginalFile(original)) {
                throw new IOException("Cannot safely remove changed configuration: " + target);
            }

            Files.delete(target);
        }

        private boolean refersToOriginalFile(FileChannel original) throws IOException {
            try (FileChannel current = open(target)) {
                try (FileLock lock = original.tryLock()) {
                    if (lock == null || !overlapsOriginalLock(current)) {
                        return false;
                    }
                }

                try (FileLock lock = current.tryLock()) {
                    return lock != null;
                }
            }
        }

        private boolean overlapsOriginalLock(FileChannel current) throws IOException {
            try (FileLock separate = current.tryLock()) {
                return false;
            } catch (OverlappingFileLockException exception) {
                return true;
            }
        }

        @Override
        public void close() throws IOException {
            if (!published) {
                CanonicalPaths.resolveDirectory(path.getParent());
                Files.delete(path);
            }
        }
    }
}
