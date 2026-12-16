package io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NotDirectoryException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;

public final class CanonicalPaths {
    private CanonicalPaths() {
    }

    public static boolean same(Path first, Path second) {
        return first.getNameCount() == second.getNameCount() && contains(first, second);
    }

    public static boolean contains(Path root, Path path) {
        if (!root.isAbsolute()
                || !path.isAbsolute()
                || root.getFileSystem() != path.getFileSystem()
                || path.getNameCount() < root.getNameCount()
                || !path.startsWith(root)
                || !root.getRoot().toString().equals(path.getRoot().toString())) {
            return false;
        }

        for (int i = 0; i < root.getNameCount(); i++) {
            if (!root.getName(i).toString().equals(path.getName(i).toString())) {
                return false;
            }
        }

        return true;
    }

    public static Path resolveDirectory(Path directory) throws IOException {
        if (!directory.isAbsolute()) {
            throw new IllegalArgumentException("directory must be absolute");
        }

        Path current = directory.getRoot();

        for (Path component : directory) {
            current = current.resolve(component);

            if (!readSafeAttributes(current).isDirectory()) {
                throw new NotDirectoryException(current.toString());
            }
        }

        return resolveWithoutRedirection(directory);
    }

    static Path resolveWithoutRedirection(Path path) throws IOException {
        Path realPath = path.toRealPath();

        if (same(path, realPath)) {
            return realPath;
        }

        if (path.equals(realPath) && same(path.toRealPath(LinkOption.NOFOLLOW_LINKS), realPath)) {
            return realPath;
        }

        // On macOS, Path.equals can be case-sensitive even on a case-insensitive volume.
        if (!path.equals(realPath) && path.toString().equalsIgnoreCase(realPath.toString())) {
            BasicFileAttributes attributes = readSafeAttributes(path);
            Object key = attributes.fileKey();
            if (attributes.isDirectory() && key != null && key.equals(readSafeAttributes(realPath).fileKey())) {
                return realPath;
            }
        }

        throw new ProjectPathViolationException("Unsafe path redirection detected");
    }

    public static BasicFileAttributes readSafeAttributes(Path path) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(
                path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);

        if (attributes.isSymbolicLink()) {
            throw new ProjectPathViolationException("Symbolic links are not allowed");
        }

        if (attributes.isOther() || (!attributes.isDirectory() && !attributes.isRegularFile())) {
            throw new ProjectPathViolationException("Unsupported filesystem entry type");
        }

        return attributes;
    }
}
