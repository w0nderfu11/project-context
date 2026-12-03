package io.github.w0nderfu11.projectcontext.core.application.registry;

import java.nio.file.Path;

public record ProjectArtifact(
        String name,
        Path rootPath
) {
}