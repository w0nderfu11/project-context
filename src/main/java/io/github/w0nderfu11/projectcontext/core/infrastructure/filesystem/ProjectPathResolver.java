package io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem;

import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import java.io.IOException;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Objects;

public final class ProjectPathResolver {
    private final ProjectRegistry projectRegistry;

    public ProjectPathResolver(ProjectRegistry projectRegistry) {
        this.projectRegistry = Objects.requireNonNull(projectRegistry, "projectRegistry must not be null");
    }

    public Path getRoot(String projectName) {
        return projectRegistry.getRoot(projectName);
    }

    public Path resolve(String projectName, Path requestedPath) throws IOException {
        Path rootPath = getRoot(projectName);

        Objects.requireNonNull(requestedPath, "requestedPath must not be null");

        Path normalizedPath = normalizeRequestedPath(rootPath, requestedPath);
        Path realRoot = resolveRoot(rootPath, normalizedPath);

        return resolveComponents(realRoot, normalizedPath);
    }

    private Path normalizeRequestedPath(Path rootPath, Path requestedPath) throws ProjectPathViolationException {
        if (!requestedPath.isAbsolute()) {
            throw new IllegalArgumentException("requestedPath must be absolute");
        }

        for (Path component : requestedPath) {
            if ("..".equals(component.toString())) {
                throw new IllegalArgumentException("requestedPath must not contain '..' segments");
            }
        }

        Path normalizedPath = requestedPath.normalize();

        if (!normalizedPath.startsWith(rootPath)) {
            throw new ProjectPathViolationException("Path is outside the registered project root");
        }

        return normalizedPath;
    }

    private Path resolveRoot(Path rootPath, Path requestedPath) throws IOException {
        Path requestedRoot = requestedPath.getRoot();

        if (rootPath.getNameCount() > 0) {
            requestedRoot = requestedRoot.resolve(requestedPath.subpath(0, rootPath.getNameCount()));
        }

        Path realRoot;

        try {
            realRoot = CanonicalPaths.resolveDirectory(requestedRoot);
        } catch (NotDirectoryException exception) {
            throw new ProjectPathViolationException("Registered project root is not a directory");
        }

        if (!CanonicalPaths.same(rootPath, realRoot)) {
            throw new ProjectPathViolationException("Unsafe project root redirection detected");
        }

        return realRoot;
    }

    private Path resolveComponents(Path rootPath, Path requestedPath) throws IOException {
        Path current = rootPath;

        for (int i = rootPath.getNameCount(); i < requestedPath.getNameCount(); i++) {
            Path component = current.resolve(requestedPath.getName(i));
            BasicFileAttributes attributes = CanonicalPaths.readSafeAttributes(component);

            if (i < requestedPath.getNameCount() - 1 && !attributes.isDirectory()) {
                throw new ProjectPathViolationException("Intermediate path component is not a directory");
            }

            Path realPath = CanonicalPaths.resolveWithoutRedirection(component);

            if (!CanonicalPaths.same(current, realPath.getParent())) {
                throw new ProjectPathViolationException("Unsafe path redirection detected");
            }

            current = realPath;
        }

        return current;
    }
}
