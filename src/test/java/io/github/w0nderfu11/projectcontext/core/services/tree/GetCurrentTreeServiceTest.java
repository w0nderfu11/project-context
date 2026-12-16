package io.github.w0nderfu11.projectcontext.core.services.tree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimitReason;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimits;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult;
import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalLimits;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GetCurrentTreeServiceTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldReturnCurrentDirectoryTree() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path nestedDirectory = Files.createDirectory(directory.resolve("main"));
        Path javaFile = Files.createFile(directory.resolve("Example.java"));
        Path textFile = Files.createFile(directory.resolve("README.txt"));
        Map<String, TreeEntryType> entries = service(project).get("project", directory).items();

        assertEquals(
                Map.of(
                        nestedDirectory.toString(),
                        TreeEntryType.DIRECTORY,
                        javaFile.toString(),
                        TreeEntryType.FILE,
                        textFile.toString(),
                        TreeEntryType.FILE),
                entries);
    }

    @Test
    void shouldReturnOnlyImmediateChildren() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path nested = Files.createDirectory(directory.resolve("main"));
        Path nestedFile = Files.createFile(nested.resolve("Example.java"));
        Map<String, TreeEntryType> entries = service(project).get("project", directory).items();

        assertEquals(Map.of(nested.toString(), TreeEntryType.DIRECTORY), entries);

        assertFalse(entries.containsKey(nestedFile.toString()));
    }

    @Test
    void shouldReturnEmptyTreeForEmptyDirectory() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("empty"));
        ListingResult<Map<String, TreeEntryType>> result = service(project).get("project", directory);

        assertTrue(result.items().isEmpty());
        assertFalse(result.truncated());
        assertEquals(new ListingResult.Skipped(0, 0), result.skipped());
    }

    @Test
    void shouldListProjectRoot() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path file = Files.createFile(project.resolve("README.md"));
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertEquals(
                Map.of(directory.toString(), TreeEntryType.DIRECTORY, file.toString(), TreeEntryType.FILE), entries);
    }

    @Test
    void shouldListNestedDirectory() throws IOException {
        Path project = project();
        Path directory = Files.createDirectories(project.resolve("src/main/java"));
        Path file = Files.createFile(directory.resolve("Example.java"));
        Map<String, TreeEntryType> entries = service(project).get("project", directory).items();

        assertEquals(Map.of(file.toString(), TreeEntryType.FILE), entries);
    }

    @Test
    void shouldNormalizeCurrentDirectorySegments() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path file = Files.createFile(directory.resolve("Example.java"));
        Path requested = directory.resolve(".");
        Map<String, TreeEntryType> entries = service(project).get("project", requested).items();

        assertEquals(Map.of(file.toString(), TreeEntryType.FILE), entries);
    }

    @Test
    void shouldRejectNullRegistry() {
        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new GetCurrentTreeService(null));

        assertEquals("projectRegistry must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullProjectName() throws IOException {
        Path project = project();
        GetCurrentTreeService service = service(project);
        NullPointerException exception = assertThrows(NullPointerException.class, () -> service.get(null, project));

        assertEquals("projectName must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullDirectoryPath() throws IOException {
        GetCurrentTreeService service = service(project());
        NullPointerException exception = assertThrows(NullPointerException.class, () -> service.get("project", null));

        assertEquals("directoryPath must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectUnregisteredProject() throws IOException {
        Path project = project();
        GetCurrentTreeService service = service(project);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.get("unknown", project));

        assertEquals("project is not registered: unknown", exception.getMessage());
    }

    @Test
    void shouldRejectDirectoryOutsideProjectRoot() throws IOException {
        Path project = project();
        Path outside = Files.createDirectory(tempDir.toRealPath().resolve("outside"));
        GetCurrentTreeService service = service(project);

        ProjectPathViolationException exception = assertThrows(ProjectPathViolationException.class,
                () -> service.get("project", outside));

        assertEquals("Path is outside the registered project root", exception.getMessage());

        assertFalse(exception.getMessage().contains(outside.toString()));
    }

    @Test
    void shouldRejectSiblingWithSimilarPrefix() throws IOException {
        Path project = project();
        Path sibling = Files.createDirectory(tempDir.toRealPath().resolve("project-backup"));
        GetCurrentTreeService service = service(project);

        assertThrows(ProjectPathViolationException.class, () -> service.get("project", sibling));
    }

    @Test
    void shouldRejectNonExistingDirectory() throws IOException {
        Path project = project();
        Path missing = project.resolve("missing");
        GetCurrentTreeService service = service(project);

        assertThrows(NoSuchFileException.class, () -> service.get("project", missing));
    }

    @Test
    void shouldRejectMissingIntermediateDirectory() throws IOException {
        Path project = project();
        Path missing = project.resolve("missing/nested");
        GetCurrentTreeService service = service(project);

        assertThrows(NoSuchFileException.class, () -> service.get("project", missing));
    }

    @Test
    void shouldRejectFileInsteadOfDirectory() throws IOException {
        Path project = project();
        Path file = Files.createFile(project.resolve("Example.java"));
        GetCurrentTreeService service = service(project);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.get("project", file));

        assertEquals("directory path must point to a directory: " + file, exception.getMessage());
    }

    @Test
    void shouldRejectRelativeDirectory() throws IOException {
        GetCurrentTreeService service = service(project());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.get("project", Path.of("src/main")));

        assertEquals("requestedPath must be absolute", exception.getMessage());
    }

    @Test
    void shouldRejectTraversalSegments() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path requested = directory.resolve("../src");
        GetCurrentTreeService service = service(project);

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> service.get("project", requested));

        assertEquals("requestedPath must not contain '..' segments", exception.getMessage());
    }

    @Test
    void shouldRejectExternalSymlinkDirectoryAsInput() throws IOException {
        Path project = project();
        Path outside = Files.createDirectory(tempDir.toRealPath().resolve("outside"));
        Path link = createSymlink(project.resolve("external-link"), outside);

        assertSymlinkInputRejected(service(project), link);
    }

    @Test
    void shouldRejectInternalSymlinkDirectoryAsInput() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path link = createSymlink(project.resolve("internal-link"), directory);

        assertSymlinkInputRejected(service(project), link);
    }

    @Test
    void shouldRejectIntermediateSymlinkDirectory() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));

        Files.createDirectory(directory.resolve("nested"));

        Path link = createSymlink(project.resolve("linked-src"), directory);

        assertSymlinkInputRejected(service(project), link.resolve("nested"));
    }

    @Test
    void shouldSkipExternalSymlinkFileEntry() throws IOException {
        Path project = project();
        Path outsideFile = Files.createFile(tempDir.toRealPath().resolve("secret.txt"));
        Path link = createSymlink(project.resolve("linked-secret.txt"), outsideFile);
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertFalse(entries.containsKey(link.toString()));

        assertTrue(entries.isEmpty());
    }

    @Test
    void shouldSkipInternalSymlinkFileEntry() throws IOException {
        Path project = project();
        Path file = Files.createFile(project.resolve("Example.java"));
        Path link = createSymlink(project.resolve("linked-example.java"), file);
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertEquals(Map.of(file.toString(), TreeEntryType.FILE), entries);

        assertFalse(entries.containsKey(link.toString()));
    }

    @Test
    void shouldSkipExternalSymlinkDirectoryEntry() throws IOException {
        Path project = project();
        Path outside = Files.createDirectory(tempDir.toRealPath().resolve("outside"));
        Path link = createSymlink(project.resolve("external-directory"), outside);
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertFalse(entries.containsKey(link.toString()));

        assertTrue(entries.isEmpty());
    }

    @Test
    void shouldSkipInternalSymlinkDirectoryEntry() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("src"));
        Path link = createSymlink(project.resolve("linked-src"), directory);
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertEquals(Map.of(directory.toString(), TreeEntryType.DIRECTORY), entries);

        assertFalse(entries.containsKey(link.toString()));
    }

    @Test
    void shouldSkipDanglingSymlinkEntry() throws IOException {
        Path project = project();

        createSymlink(project.resolve("broken-link"), project.resolve("missing.txt"));

        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertTrue(entries.isEmpty());
        assertFalse(false);
    }

    @Test
    void shouldSkipSymbolicLinkCycleEntry() throws IOException {
        Path project = project();
        Path link = project.resolve("cycle-link");

        createSymlink(link, link);

        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertTrue(entries.isEmpty());
    }

    @Test
    void shouldPreserveValidEntriesAlongsideUnsafeEntries() throws IOException {
        Path project = project();
        Path file = Files.createFile(project.resolve("Example.java"));
        Path directory = Files.createDirectory(project.resolve("src"));
        Path outsideFile = Files.createFile(tempDir.toRealPath().resolve("secret.txt"));
        Path link = createSymlink(project.resolve("linked-secret.txt"), outsideFile);
        Map<String, TreeEntryType> entries = service(project).get("project", project).items();

        assertEquals(
                Map.of(file.toString(), TreeEntryType.FILE, directory.toString(), TreeEntryType.DIRECTORY), entries);

        assertFalse(entries.containsKey(link.toString()));
    }

    @Test
    void shouldRejectProjectRootReplacedWithFile() throws IOException {
        Path project = project();
        GetCurrentTreeService service = service(project);

        Files.delete(project);
        Files.createFile(project);

        ProjectPathViolationException exception = assertThrows(ProjectPathViolationException.class,
                () -> service.get("project", project));

        assertEquals("Registered project root is not a directory", exception.getMessage());
    }

    @Test
    void shouldRejectNullAccessPolicy() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", project()));

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new GetCurrentTreeService(registry, null));

        assertEquals("accessPolicy must not be null", exception.getMessage());
    }

    @Test
    void shouldReturnOnlyAllowedEntriesFromProjectRoot() throws IOException {
        Path project = project();

        Files.createFile(project.resolve("secret.txt"));
        Files.createFile(project.resolve("debug.LOG"));
        Files.createFile(project.resolve("local.json"));
        Files.createDirectory(project.resolve("private"));

        Path file = Files.createFile(project.resolve("README.md"));
        Path directory = Files.createDirectory(project.resolve("src"));
        Files.createFile(directory.resolve("local.json"));

        PolicyRules global = new PolicyRules(List.of("secret.txt"), List.of(".log"), List.of(), List.of());
        PolicyRules rules = new PolicyRules(List.of(), List.of(), List.of("local.json"), List.of("private"));
        GetCurrentTreeService service = service(project, new PolicyConfiguration(global, Map.of("project", rules)));

        assertEquals(
                Map.of(file.toString(), TreeEntryType.FILE, directory.toString(), TreeEntryType.DIRECTORY),
                service.get("project", project).items());
        assertEquals(
                Map.of(directory.resolve("local.json").toString(), TreeEntryType.FILE),
                service.get("project", directory).items());
    }

    @Test
    void shouldRejectListingExcludedDirectoryAndItsDescendant() throws IOException {
        Path project = project();
        Path directory = Files.createDirectory(project.resolve("private"));
        Path nested = Files.createDirectory(directory.resolve("nested"));
        PolicyRules global = new PolicyRules(List.of(), List.of(), List.of(), List.of("private"));
        GetCurrentTreeService service = service(project, new PolicyConfiguration(global, Map.of()));

        ProjectAccessDeniedException directError = assertThrows(ProjectAccessDeniedException.class,
                () -> service.get("project", directory));
        ProjectAccessDeniedException nestedError = assertThrows(ProjectAccessDeniedException.class,
                () -> service.get("project", nested));

        assertEquals("Access denied by GLOBAL DIRECTORY_PATH rule: private", directError.getMessage());
        assertEquals("Access denied by GLOBAL DIRECTORY_PATH rule: private", nestedError.getMessage());
    }

    @Test
    void shouldReturnCompleteResultAtLimitAndTruncateOnAdditionalMatch() throws IOException {
        Path root = project();
        Files.createFile(root.resolve("matchA.txt"));
        Files.createFile(root.resolve("matchB.txt"));
        GetCurrentTreeService service = limitedService(root, 2, 4, 4096, () -> 0L);
        ListingResult<Map<String, TreeEntryType>> complete = service.get("project", root);

        assertEquals(2, complete.items().size());
        assertFalse(complete.truncated());
        assertTrue(complete.limitReasons().isEmpty());
        assertEquals(new ListingResult.Skipped(0, 0), complete.skipped());

        Files.createFile(root.resolve("matchC.txt"));

        ListingResult<Map<String, TreeEntryType>> partial = service.get("project", root);

        assertEquals(2, partial.items().size());
        assertTrue(partial.truncated());
        assertEquals(List.of(ListingLimitReason.RESULT_LIMIT), partial.limitReasons());
    }

    @Test
    void shouldReportDisappearedEntryWithoutTruncation() throws IOException {
        Path root = project();
        Path entry = Files.createFile(root.resolve("missing.txt"));
        GetCurrentTreeService service = limitedService(root, 3, 3, 4096, deleteBeforeResolution(entry));
        ListingResult<Map<String, TreeEntryType>> result = service.get("project", root);

        assertTrue(result.items().isEmpty());
        assertFalse(result.truncated());
        assertTrue(result.limitReasons().isEmpty());
        assertEquals(new ListingResult.Skipped(0, 1), result.skipped());
    }

    @Test
    void shouldHideDisappearedEntryExcludedByPolicy() throws IOException {
        Path root = project();
        Path entry = Files.createFile(root.resolve("missing.log"));
        GetCurrentTreeService service = limitedService(root, 3, 3, 4096, deleteBeforeResolution(entry));
        ListingResult<Map<String, TreeEntryType>> result = service.get("project", root);

        assertFalse(Files.exists(entry));
        assertTrue(result.items().isEmpty());
        assertFalse(result.truncated());
        assertEquals(new ListingResult.Skipped(0, 0), result.skipped());
    }

    @Test
    void shouldCountExcludedEntriesAgainstVisitLimit() throws IOException {
        Path root = project();
        Files.createFile(root.resolve("a.log"));
        Files.createFile(root.resolve("b.log"));
        GetCurrentTreeService service = limitedService(root, 3, 1, 4096, () -> 0L);
        ListingResult<Map<String, TreeEntryType>> result = service.get("project", root);

        assertTrue(result.items().isEmpty());
        assertEquals(List.of(ListingLimitReason.ENTRY_VISIT_LIMIT), result.limitReasons());
    }

    @Test
    void shouldCheckDeadlineDuringDirectoryIteration() throws IOException {
        Path root = project();
        Files.createFile(root.resolve("matchA.txt"));
        Files.createFile(root.resolve("matchB.txt"));
        AtomicLong clock = new AtomicLong();
        GetCurrentTreeService service = limitedService(root, 5, 5, 4096, clock::getAndIncrement);
        ListingResult<Map<String, TreeEntryType>> result = service.get("project", root);

        assertTrue(result.truncated());
        assertEquals(List.of(ListingLimitReason.TIME_LIMIT), result.limitReasons());
        assertTrue(result.items().size() < 2);
    }

    @Test
    void shouldMeasureEscapedUtf8AndIncludeMetadataInResponseLimit() throws IOException {
        Path root = project();
        Path file = Files.createFile(root.resolve("match-\u00e9-\uD83D\uDE00.txt"));
        ObjectMapper mapper = new ObjectMapper();
        int exact = mapper.writeValueAsBytes(Map.of(
                "entries", Map.of(file.toRealPath().toString(), "FILE"),
                "truncated", false,
                "limitReasons", List.of(),
                "skipped", new ListingResult.Skipped(0, 0))).length;

        GetCurrentTreeService service = limitedService(root, 3, 3, exact, () -> 0L);
        ListingResult<Map<String, TreeEntryType>> complete = service.get("project", root);

        assertFalse(complete.truncated());
        assertEquals(1, complete.items().size());

        GetCurrentTreeService smaller = limitedService(root, 3, 3, exact - 1, () -> 0L);
        ListingResult<Map<String, TreeEntryType>> result = smaller.get("project", root);

        assertEquals(List.of(ListingLimitReason.RESPONSE_SIZE_LIMIT), result.limitReasons());
        assertTrue(result.items().isEmpty());

        Files.createFile(root.resolve("matchB.txt"));
        ListingResult<Map<String, TreeEntryType>> partial = service.get("project", root);

        assertTrue(partial.truncated());
        assertTrue(mapper.writeValueAsBytes(Map.of(
                "entries", partial.items(),
                "truncated", partial.truncated(),
                "limitReasons", partial.limitReasons(),
                "skipped", partial.skipped())).length <= exact);
    }

    private LongSupplier deleteBeforeResolution(Path entry) {
        AtomicLong checks = new AtomicLong();

        return () -> {
            if (checks.incrementAndGet() == 3) {
                try {
                    Files.delete(entry);
                } catch (IOException exception) {
                    throw new UncheckedIOException(exception);
                }
            }

            return 0L;
        };
    }

    private GetCurrentTreeService limitedService(
            Path root, int results, int visits, int bytes, LongSupplier clock) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        PolicyRules rules = new PolicyRules(List.of(), List.of(".log"), List.of(), List.of());
        PolicyConfiguration configuration = new PolicyConfiguration(rules, Map.of());
        ListingLimits limits = new ListingLimits(results, bytes, new TraversalLimits(visits, Duration.ofNanos(3)));

        return new GetCurrentTreeService(registry, new ProjectAccessPolicy(registry, configuration), limits, clock);
    }

    private Path project() throws IOException {
        return Files.createDirectory(tempDir.toRealPath().resolve("project"));
    }

    private GetCurrentTreeService service(Path project) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", project));

        return new GetCurrentTreeService(registry);
    }

    private GetCurrentTreeService service(Path project, PolicyConfiguration configuration) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", project));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, configuration);

        return new GetCurrentTreeService(registry, accessPolicy);
    }

    private Path createSymlink(Path link, Path target) {
        try {
            return Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "Symbolic links are not available: " + exception.getClass().getSimpleName());

            throw new AssertionError("Unreachable");
        }
    }

    private void assertSymlinkInputRejected(GetCurrentTreeService service, Path requestedPath) {
        ProjectPathViolationException exception = assertThrows(ProjectPathViolationException.class,
                () -> service.get("project", requestedPath));

        assertEquals("Symbolic links are not allowed", exception.getMessage());
    }
}
