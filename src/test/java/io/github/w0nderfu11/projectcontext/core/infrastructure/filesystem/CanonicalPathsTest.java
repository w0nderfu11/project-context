package io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CanonicalPathsTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldCompareRootAndCompleteComponentsExactly() throws IOException {
        Path parent = tempDir.toRealPath();
        Path root = parent.resolve("Case");
        Path sibling = parent.resolve("case");
        Path child = root.resolve("nested/file.txt");

        assertTrue(CanonicalPaths.same(root, root));
        assertTrue(CanonicalPaths.contains(root, root));
        assertTrue(CanonicalPaths.contains(root, child));
        assertTrue(CanonicalPaths.contains(root.getRoot(), child));

        assertFalse(CanonicalPaths.same(root, child));
        assertFalse(CanonicalPaths.same(root, sibling));
        assertFalse(CanonicalPaths.contains(root, sibling));
        assertFalse(CanonicalPaths.contains(root, sibling.resolve("nested/file.txt")));
        assertFalse(CanonicalPaths.contains(root, parent.resolve("CaseBackup")));
        assertFalse(CanonicalPaths.contains(root, parent));
        assertFalse(CanonicalPaths.contains(root, Path.of("Case")));
    }

    @Test
    void shouldDistinguishFileSystemRoots() throws IOException {
        Path root = tempDir.toRealPath().getRoot();

        for (Path other : root.getFileSystem().getRootDirectories()) {
            if (!root.equals(other)) {
                assertFalse(CanonicalPaths.same(root, other));
                assertFalse(CanonicalPaths.contains(root, other.resolve("project")));
                return;
            }
        }

        assumeTrue(false, "Multiple filesystem roots required");
    }
}
