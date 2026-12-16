package io.github.w0nderfu11.projectcontext.core.services.reading;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BatchReadServiceTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldReadMultipleFilesInOrder() throws IOException {
        Path project = project();
        Path first = write(project, "A.java", "A");
        Path second = write(project, "B.java", "B");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(second, first));

        assertEquals(List.of(second, first), result.stream().map(BatchReadResult::request).toList());
        assertEquals("B", result.get(0).content());
        assertEquals("A", result.get(1).content());

        assertNull(result.get(0).error());
        assertNull(result.get(1).error());
    }

    @Test
    void shouldReadDistinctFilesDifferingOnlyInCase() throws IOException {
        Path project = project();
        Path first = write(project, "Marker.txt", "alpha");
        Path second = project.resolve("marker.txt");

        assumeTrue(Files.notExists(second), "Case-sensitive directory required");

        Files.writeString(second, "beta");

        assertBatchContent(project, second, first, "beta", "alpha");
    }

    @Test
    void shouldReadCaseInsensitiveAliasesIndependently() throws IOException {
        Path project = project();
        Path file = write(project, "Marker.txt", "alpha");
        Path alias = project.resolve("marker.txt");

        assumeTrue(file.equals(alias) && Files.exists(alias), "Case-insensitive paths and aliases required");

        assertBatchContent(project, file, alias, "alpha", "alpha");
    }

    @Test
    void shouldAllowTenFiles() throws IOException {
        Path project = project();
        List<Path> files = new ArrayList<>();

        for (int i = 0; i < 10; i++) {
            files.add(write(project, "File" + i + ".java", "content" + i));
        }

        List<BatchReadResult<Path>> result = service(project).read("project", files);

        assertEquals(10, result.size());

        for (int i = 0; i < files.size(); i++) {
            assertEquals("content" + i, result.get(i).content());
        }
    }

    @Test
    void shouldContinueAfterMissingFile() throws IOException {
        Path project = project();
        Path missing = project.resolve("Missing.java");
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(missing, valid));

        assertEquals(2, result.size());

        assertNull(result.get(0).content());
        assertEquals("File not found", result.get(0).error());

        assertEquals("ok", result.get(1).content());
        assertNull(result.get(1).error());
    }

    @Test
    void shouldTreatEmptyFileAsSuccess() throws IOException {
        Path project = project();
        Path empty = Files.createFile(project.resolve("Empty.java"));

        BatchReadResult<Path> result = service(project)
                .read("project", List.of(empty))
                .get(0);

        assertEquals("", result.content());
        assertNull(result.error());
    }

    @Test
    void shouldRejectOversizedFileWithoutStoppingBatch() throws IOException {
        Path project = project();
        Path large = write(project, "Large.java", "x".repeat(256 * 1024 + 1));
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(large, valid));

        assertNull(result.get(0).content());

        assertEquals("file exceeds maximum allowed size: 262144 bytes", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectMalformedUtf8WithoutStoppingBatch() throws IOException {
        Path project = project();
        Path invalid = Files.write(project.resolve("Invalid.java"), new byte[] {(byte) 0xC3, (byte) 0x28});
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(invalid, valid));

        assertNull(result.get(0).content());

        assertEquals("Unable to read the requested file", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectOutsideFileWithoutStoppingBatch() throws IOException {
        Path project = project();
        Path outside = Files.writeString(tempDir.toRealPath().resolve("Secret.java"), "secret");
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(outside, valid));

        assertNull(result.get(0).content());

        assertEquals("Unable to read the requested file", result.get(0).error());

        assertFalse(result.get(0).error().contains(outside.toString()));

        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectTraversalWithoutStoppingBatch() throws IOException {
        Path project = project();
        Path invalid = project.resolve("src/../Valid.java");
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(invalid, valid));

        assertNull(result.get(0).content());

        assertEquals("Unable to read the requested file", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectSymlinkWithoutStoppingBatch() throws IOException {
        Path project = project();
        Path target = write(project, "Target.java", "target");
        Path link = createSymlink(project.resolve("Linked.java"), target);
        Path valid = write(project, "Valid.java", "ok");
        List<BatchReadResult<Path>> result = service(project).read("project", List.of(link, valid));

        assertNull(result.get(0).content());

        assertEquals("Unable to read the requested file", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectNullReadFileService() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> new BatchReadService(null));

        assertEquals("readFileService must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullProjectName() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");
        BatchReadService service = service(project);

        assertThrows(NullPointerException.class, () -> service.read(null, List.of(file)));

        assertThrows(NullPointerException.class,
                () -> service.readRanges(null, List.of(new FileRangeRequest(file, 1, 1))));
    }

    @Test
    void shouldRejectNullBatch() throws IOException {
        BatchReadService service = service(project());

        assertThrows(NullPointerException.class, () -> service.read("project", null));
        assertThrows(NullPointerException.class, () -> service.readRanges("project", null));
    }

    @Test
    void shouldRejectEmptyBatch() throws IOException {
        BatchReadService service = service(project());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.read("project", List.of()));

        assertEquals("Batch size must be between 1 and 10", exception.getMessage());
    }

    @Test
    void shouldRejectMoreThanTenFiles() throws IOException {
        Path project = project();
        List<Path> paths = new ArrayList<>();

        for (int i = 0; i < 11; i++) {
            paths.add(project.resolve("File" + i + ".java"));
        }

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service(project).read("project", paths));

        assertEquals("Batch size must be between 1 and 10", exception.getMessage());
    }

    @Test
    void shouldRejectDuplicatePaths() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service(project).read("project", List.of(file, file)));

        assertEquals("Batch must not contain duplicate entries", exception.getMessage());
    }

    @Test
    void shouldRejectNullEntry() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");
        List<Path> paths = Arrays.asList(file, null);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service(project).read("project", paths));

        assertEquals("Batch must not contain null entries", exception.getMessage());
    }

    @Test
    void shouldRejectUnknownProjectForWholeBatch() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");
        BatchReadService service = service(project);

        assertThrows(IllegalArgumentException.class, () -> service.read("unknown", List.of(file)));

        assertThrows(IllegalArgumentException.class,
                () -> service.readRanges("unknown", List.of(new FileRangeRequest(file, 1, 1))));
    }

    @Test
    void shouldAllowDifferentRangesOfSameFile() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "first\nsecond\nthird\nfourth\n");
        FileRangeRequest first = new FileRangeRequest(file, 1, 2);
        FileRangeRequest second = new FileRangeRequest(file, 3, 4);
        List<BatchReadResult<FileRangeRequest>> result = service(project).readRanges("project", List.of(first, second));

        assertEquals(List.of(first, second), result.stream().map(BatchReadResult::request).toList());
        assertEquals("first\nsecond", result.get(0).content());
        assertEquals("third\nfourth", result.get(1).content());
    }

    @Test
    void shouldHandleInvalidRangeIndependently() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "hello");
        FileRangeRequest invalid = new FileRangeRequest(file, 10, 5);
        FileRangeRequest valid = new FileRangeRequest(file, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(invalid, valid));

        assertNull(result.get(0).content());

        assertEquals("invalid line range: startLine=10, endLine=5", result.get(0).error());
        assertEquals("hello", result.get(1).content());
    }

    @Test
    void shouldRejectRangeOver300LinesIndependently() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "hello");
        FileRangeRequest invalid = new FileRangeRequest(file, 1, 301);
        FileRangeRequest valid = new FileRangeRequest(file, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(invalid, valid));

        assertEquals("line range exceeds maximum allowed lines: 300", result.get(0).error());
        assertEquals("hello", result.get(1).content());
    }

    @Test
    void shouldRejectOversizedRangeResultIndependently() throws IOException {
        Path project = project();
        Path large = write(project, "Large.java", "x".repeat(256 * 1024 + 1));
        Path valid = write(project, "Valid.java", "ok");
        FileRangeRequest invalidRequest = new FileRangeRequest(large, 1, 1);
        FileRangeRequest validRequest = new FileRangeRequest(valid, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(invalidRequest, validRequest));

        assertEquals("file range exceeds maximum allowed size: 262144 bytes", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldHandleMissingRangeFileIndependently() throws IOException {
        Path project = project();
        Path missing = project.resolve("Missing.java");
        Path valid = write(project, "Valid.java", "ok");
        FileRangeRequest missingRequest = new FileRangeRequest(missing, 1, 1);
        FileRangeRequest validRequest = new FileRangeRequest(valid, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(missingRequest, validRequest));

        assertEquals("File not found", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectOutsideRangeWithoutExposingPath() throws IOException {
        Path project = project();
        Path outside = Files.writeString(tempDir.toRealPath().resolve("Secret.java"), "secret");
        Path valid = write(project, "Valid.java", "ok");
        FileRangeRequest outsideRequest = new FileRangeRequest(outside, 1, 1);
        FileRangeRequest validRequest = new FileRangeRequest(valid, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(outsideRequest, validRequest));

        assertNull(result.get(0).content());

        assertEquals("Unable to read the requested file", result.get(0).error());

        assertFalse(result.get(0).error().contains(outside.toString()));

        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectSymlinkRangeWithoutStoppingBatch() throws IOException {
        Path project = project();
        Path target = write(project, "Target.java", "target");
        Path link = createSymlink(project.resolve("Linked.java"), target);
        Path valid = write(project, "Valid.java", "ok");
        FileRangeRequest linkedRequest = new FileRangeRequest(link, 1, 1);
        FileRangeRequest validRequest = new FileRangeRequest(valid, 1, 1);

        List<BatchReadResult<FileRangeRequest>> result =
                service(project).readRanges("project", List.of(linkedRequest, validRequest));

        assertEquals("Unable to read the requested file", result.get(0).error());
        assertEquals("ok", result.get(1).content());
    }

    @Test
    void shouldRejectIdenticalRangeRequests() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");
        FileRangeRequest request = new FileRangeRequest(file, 1, 10);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service(project).readRanges("project", List.of(request, new FileRangeRequest(file, 1, 10))));

        assertEquals("Batch must not contain duplicate entries", exception.getMessage());
    }

    @Test
    void shouldRejectMoreThanTenRangeRequests() throws IOException {
        Path project = project();
        Path file = write(project, "A.java", "A");
        List<FileRangeRequest> requests = new ArrayList<>();

        for (int i = 1; i <= 11; i++) {
            requests.add(new FileRangeRequest(file, i, i));
        }

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service(project).readRanges("project", requests));

        assertEquals("Batch size must be between 1 and 10", exception.getMessage());
    }

    @Test
    void shouldContinueAfterFileExcludedByPolicy() throws IOException {
        Path project = project();
        Path first = write(project, "first.txt", "first");
        Path excluded = write(project, "server.log", "excluded content");
        Path last = write(project, "last.txt", "last");
        PolicyRules global = new PolicyRules(List.of(), List.of(".log"), List.of(), List.of());
        BatchReadService service = service(project, new PolicyConfiguration(global, Map.of()));
        List<Path> files = List.of(first, excluded, last);
        List<BatchReadResult<Path>> result = service.read("project", files);

        assertEquals(files, result.stream().map(BatchReadResult::request).toList());
        assertEquals("first", result.get(0).content());
        assertNull(result.get(0).error());
        assertNull(result.get(1).content());
        assertEquals("Access denied by GLOBAL EXTENSION rule: .log", result.get(1).error());
        assertEquals("last", result.get(2).content());
        assertNull(result.get(2).error());
    }

    @Test
    void shouldContinueAfterRangeExcludedByPolicy() throws IOException {
        Path project = project();
        Path allowed = write(project, "allowed.txt", "first\nsecond\nthird");
        Path excluded = write(project, "private.txt", "excluded content");
        PolicyRules rules = new PolicyRules(List.of(), List.of(), List.of("private.txt"), List.of());
        BatchReadService service = service(
                project, new PolicyConfiguration(PolicyRules.empty(), Map.of("project", rules)));

        FileRangeRequest first = new FileRangeRequest(allowed, 1, 1);
        FileRangeRequest denied = new FileRangeRequest(excluded, 1, 1);
        FileRangeRequest last = new FileRangeRequest(allowed, 2, 3);
        List<FileRangeRequest> requests = List.of(first, denied, last);
        List<BatchReadResult<FileRangeRequest>> result = service.readRanges("project", requests);

        assertEquals(requests, result.stream().map(BatchReadResult::request).toList());
        assertEquals("first", result.get(0).content());
        assertNull(result.get(0).error());
        assertNull(result.get(1).content());
        assertEquals("Access denied by PROJECT FILE_PATH rule: private.txt", result.get(1).error());
        assertEquals("second\nthird", result.get(2).content());
        assertNull(result.get(2).error());
    }

    @Test
    void shouldReadFilesAndRangesWithEmptyPolicy() throws IOException {
        Path project = project();
        Path file = write(project, ".env", "first\nsecond");
        FileRangeRequest request = new FileRangeRequest(file, 2, 2);
        BatchReadService service = service(project, PolicyConfiguration.empty());
        BatchReadResult<Path> full = service.read("project", List.of(file)).get(0);
        BatchReadResult<FileRangeRequest> range = service.readRanges("project", List.of(request)).get(0);

        assertEquals("first\nsecond", full.content());
        assertNull(full.error());
        assertEquals("second", range.content());
        assertNull(range.error());
    }

    private void assertBatchContent(
            Path project, Path first, Path second, String firstContent, String secondContent) throws IOException {
        BatchReadService service = service(project);
        Path missing = project.resolve("missing.txt");
        List<BatchReadResult<Path>> files = service.read("project", List.of(first, missing, second));

        assertEquals(3, files.size());
        assertEquals(first.toString(), files.get(0).request().toString());
        assertEquals(firstContent, files.get(0).content());
        assertEquals("File not found", files.get(1).error());
        assertEquals(second.toString(), files.get(2).request().toString());
        assertEquals(secondContent, files.get(2).content());

        List<BatchReadResult<FileRangeRequest>> ranges = service.readRanges(
                "project",
                List.of(
                        new FileRangeRequest(first, 1, 1), new FileRangeRequest(missing, 1, 1),
                        new FileRangeRequest(second, 1, 1)));

        assertEquals(3, ranges.size());
        assertEquals(first.toString(), ranges.get(0).request().filePath().toString());
        assertEquals(firstContent, ranges.get(0).content());
        assertEquals("File not found", ranges.get(1).error());
        assertEquals(second.toString(), ranges.get(2).request().filePath().toString());
        assertEquals(secondContent, ranges.get(2).content());
    }

    private Path project() throws IOException {
        return Files.createDirectory(tempDir.toRealPath().resolve("project"));
    }

    private Path write(Path directory, String fileName, String content) throws IOException {
        return Files.writeString(directory.resolve(fileName), content);
    }

    private BatchReadService service(Path project) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", project));
        ReadFileService readFileService = new ReadFileService(registry);

        return new BatchReadService(readFileService);
    }

    private BatchReadService service(Path project, PolicyConfiguration configuration) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", project));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, configuration);
        ReadFileService readFileService = new ReadFileService(registry, accessPolicy);

        return new BatchReadService(readFileService);
    }

    private Path createSymlink(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "Symbolic links are not available: " + exception.getClass().getSimpleName());

            throw new AssertionError("Unreachable");
        }
    }
}
