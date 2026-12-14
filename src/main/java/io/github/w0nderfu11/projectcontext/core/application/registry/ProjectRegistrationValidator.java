package io.github.w0nderfu11.projectcontext.core.application.registry;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

public final class ProjectRegistrationValidator {

    private ProjectRegistrationValidator() {
    }

    public static Path validateAndResolve(
            String name,
            Path path
    ) throws IOException {

        Objects.requireNonNull(name, "project name must not be null");
        Objects.requireNonNull(path, "project path must not be null");

        if (name.isBlank()) {
            throw new IllegalArgumentException(
                    "project name must not be blank"
            );
        }

        if (!path.isAbsolute()) {
            throw new IllegalArgumentException(
                    "project path must be absolute: " + path
            );
        }

        if (!Files.exists(path)) {
            throw new IllegalArgumentException(
                    "project path does not exist: " + path
            );
        }

        if (!Files.isDirectory(path)) {
            throw new IllegalArgumentException(
                    "project path must be a directory: " + path
            );
        }

        return path.toRealPath();
    }
}