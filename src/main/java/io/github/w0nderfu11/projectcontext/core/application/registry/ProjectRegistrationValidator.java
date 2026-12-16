package io.github.w0nderfu11.projectcontext.core.application.registry;

import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.CanonicalPaths;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

public final class ProjectRegistrationValidator {
    private ProjectRegistrationValidator() {
    }

    public static Path validateAndResolve(String name, Path path) throws IOException {
        validate(name, path);

        return path.toRealPath();
    }

    static Path validateSavedRoot(String name, Path path) throws IOException {
        try {
            validate(name, path);

            Path realPath = CanonicalPaths.resolveDirectory(path);

            if (!CanonicalPaths.same(path, realPath)) {
                throw new IllegalArgumentException("saved project root is not canonical");
            }

            return realPath;
        } catch (IllegalArgumentException | IOException exception) {
            throw new IllegalArgumentException(
                    "Invalid saved root for project '" + name + "': " + exception.getMessage(), exception);
        }
    }

    private static void validate(String name, Path path) {
        Objects.requireNonNull(name, "project name must not be null");
        Objects.requireNonNull(path, "project path must not be null");

        if (name.isBlank()) {
            throw new IllegalArgumentException("project name must not be blank");
        }

        if (!path.isAbsolute()) {
            throw new IllegalArgumentException("project path must be absolute: " + path);
        }

        if (!Files.exists(path)) {
            throw new IllegalArgumentException("project path does not exist: " + path);
        }

        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException("project path must be a directory: " + path);
        }
    }
}
