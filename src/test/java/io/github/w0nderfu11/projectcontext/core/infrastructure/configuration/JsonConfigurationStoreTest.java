package io.github.w0nderfu11.projectcontext.core.infrastructure.configuration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class JsonConfigurationStoreTest {
    private static final String VALID_JSON = """
            {
              "name": "sample",
              "labels": {"language": "English"}
            }
            """;

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadTypedConfiguration() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        Files.writeString(file, VALID_JSON);

        assertEquals(new Settings("sample", Map.of("language", "English")), store(file).load());
    }

    @Test
    void shouldReadAndWriteThroughCaseInsensitiveDirectoryAlias() throws IOException {
        Path directory = Files.createDirectory(tempDir.toRealPath().resolve("Config"));
        Path alias = directory.resolveSibling("config");

        assumeTrue(Files.exists(alias), "Case-insensitive alias required");

        Path file = directory.resolve("settings.json");
        Settings settings = new Settings("first", Map.of());
        JsonConfigurationStore<Settings> store = store(alias.resolve("settings.json"));

        store.save(settings);

        assertEquals(settings, store(file).load());
        assertEquals(settings, store.load());
    }

    @Test
    void shouldCreateAndReplaceFileWithStableSerialization() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        JsonConfigurationStore<Settings> store = store(file);
        Settings initial = new Settings("first", Map.of());
        Settings replacement = new Settings("second", Map.of("theme", "dark"));

        store.save(initial);
        assertEquals(initial, store.load());

        store.save(replacement);
        byte[] saved = Files.readAllBytes(file);
        Settings loaded = store.load();

        assertEquals(replacement, loaded);

        store.save(loaded);
        assertArrayEquals(saved, Files.readAllBytes(file));
        assertOnlyTargetRemains(file);
    }

    @Test
    void shouldRejectMalformedJsonAndTrailingTokens() throws IOException {
        assertInvalidConfigurations("{", VALID_JSON + " {}");
    }

    @Test
    void shouldRejectNullRootWithConfigurationDescription() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        Files.writeString(file, "null");

        IOException exception = assertThrows(IOException.class, store(file)::load);

        assertEquals("Settings must be an object", exception.getMessage());
    }

    @Test
    void shouldRejectMissingNullAndUnknownProperties() throws IOException {
        assertInvalidConfigurations("{\"labels\": {}}", "{\"name\": null, \"labels\": {}}",
                "{\"name\": \"first\", \"labels\": {}, \"extra\": true}");
    }

    @Test
    void shouldRejectDuplicatePropertiesAndNestedMapKeys() throws IOException {
        assertInvalidConfigurations("{\"name\": \"first\", \"name\": \"second\", \"labels\": {}}",
                "{\"name\": \"first\", \"labels\": {\"theme\": \"dark\", \"theme\": \"light\"}}");
    }

    @Test
    void shouldRejectScalarCoercionIntoText() throws IOException {
        assertInvalidConfigurations(
                VALID_JSON.replace("\"sample\"", "true"), VALID_JSON.replace("\"sample\"", "17"),
                VALID_JSON.replace("\"sample\"", "1.5"));
    }

    @Test
    void shouldFailWhenConfigurationFileIsMissingOnLoad() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");

        assertThrows(NoSuchFileException.class, store(file)::load);
        assertFalse(Files.exists(file));
    }

    @Test
    void shouldFailWhenParentDirectoryIsMissingOnSave() throws IOException {
        Path parent = tempDir.toRealPath().resolve("missing");
        JsonConfigurationStore<Settings> store = store(parent.resolve("settings.json"));

        assertThrows(NoSuchFileException.class, () -> store.save(new Settings("first", Map.of())));
        assertFalse(Files.exists(parent));
    }

    @Test
    void shouldRejectParentTraversalBeforeNormalization() throws IOException {
        Path file = tempDir.toRealPath().resolve("sub/../settings.json");

        assertThrows(IllegalArgumentException.class, () -> store(file));
    }

    @Test
    void shouldRejectDirectoryAsConfigurationTarget() throws IOException {
        Path directory = Files.createDirectory(tempDir.toRealPath().resolve("settings.json"));
        JsonConfigurationStore<Settings> store = store(directory);
        IOException exception = assertThrows(IOException.class, store::load);

        assertEquals("Settings must be a regular file", exception.getMessage());
        assertThrows(IOException.class, () -> store.save(new Settings("first", Map.of())));
        assertTrue(Files.isDirectory(directory));
        assertOnlyTargetRemains(directory);
    }

    @Test
    void shouldRejectSymbolicLinkAtTarget() throws IOException {
        Path directory = tempDir.toRealPath();
        Path original = Files.writeString(directory.resolve("original.json"), VALID_JSON);
        Path link = directory.resolve("settings.json");
        createSymbolicLink(link, original);

        JsonConfigurationStore<Settings> store = store(link);

        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(new Settings("first", Map.of())));
        assertTrue(Files.isSymbolicLink(link));
        assertEquals(VALID_JSON, Files.readString(original));
    }

    @Test
    void shouldRejectSymbolicLinkInAncestorDirectory() throws IOException {
        Path directory = tempDir.toRealPath();
        Path real = Files.createDirectory(directory.resolve("real"));
        Path nested = Files.createDirectory(real.resolve("nested"));
        Path original = Files.writeString(nested.resolve("settings.json"), VALID_JSON);
        Path link = directory.resolve("alias");
        createSymbolicLink(link, real);

        JsonConfigurationStore<Settings> store = store(link.resolve("nested/settings.json"));

        assertThrows(IOException.class, store::load);
        assertThrows(IOException.class, () -> store.save(new Settings("first", Map.of())));
        assertEquals(VALID_JSON, Files.readString(original));
        assertOnlyTargetRemains(original);
    }

    @Test
    void shouldRejectJunctionToCaseDistinctConfigurationDirectory() throws Exception {
        assumeTrue(File.separatorChar == '\\', "Windows junction required");

        Path directory = tempDir.toRealPath();
        Path target = Files.createDirectory(directory.resolve("config"));
        Path junction = directory.resolve("Config");

        assumeTrue(Files.notExists(junction), "Case-sensitive directory required");

        Path original = Files.writeString(target.resolve("settings.json"), VALID_JSON);

        Process process = new ProcessBuilder("cmd.exe", "/d", "/c", "mklink", "/J", "Config", "config")
                .directory(directory.toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();

        assumeTrue(process.waitFor() == 0, "Junction creation unavailable");

        try {
            assertEquals(target.toString(), junction.toRealPath().toString());

            JsonConfigurationStore<Settings> store = store(junction.resolve("settings.json"));

            assertThrows(IOException.class, store::load);
            assertThrows(IOException.class, () -> store.save(new Settings("first", Map.of())));
            assertEquals(VALID_JSON, Files.readString(original));
        } finally {
            Files.delete(junction);
        }
    }

    @Test
    void shouldRejectNullConfigurationOnSave() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        JsonConfigurationStore<Settings> store = store(file);

        assertThrows(NullPointerException.class, () -> store.save(null));
        assertFalse(Files.exists(file));
    }

    @Test
    void shouldPreserveExistingFileWhenSerializationFails() throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        JsonConfigurationStore<Settings> store = store(file);
        Settings invalid = new Settings("first", Collections.singletonMap(null, "value"));
        Files.writeString(file, VALID_JSON);

        assertThrows(IOException.class, () -> store.save(invalid));
        assertEquals(VALID_JSON, Files.readString(file));
        assertOnlyTargetRemains(file);
    }

    @Test
    void shouldCleanUpTemporaryFileWhenReplacementFailsOnWindows() throws IOException {
        assumeTrue(File.separatorChar == '\\', "Windows file attributes required");

        Path file = tempDir.toRealPath().resolve("settings.json");
        JsonConfigurationStore<Settings> store = store(file);
        Files.writeString(file, VALID_JSON);

        Files.setAttribute(file, "dos:readonly", true);
        try {
            assertThrows(IOException.class, () -> store.save(new Settings("first", Map.of())));
        } finally {
            Files.setAttribute(file, "dos:readonly", false);
        }

        assertEquals(VALID_JSON, Files.readString(file));
        assertOnlyTargetRemains(file);
    }

    private JsonConfigurationStore<Settings> store(Path file) {
        return new JsonConfigurationStore<>(file, Settings.class, "Settings");
    }

    private void assertInvalidConfigurations(String... configurations) throws IOException {
        Path file = tempDir.toRealPath().resolve("settings.json");
        JsonConfigurationStore<Settings> store = store(file);

        for (String json : configurations) {
            Files.writeString(file, json);
            assertThrows(IOException.class, store::load, json);
        }
    }

    private void createSymbolicLink(Path link, Path target) {
        try {
            Files.createSymbolicLink(link, target);
        } catch (UnsupportedOperationException | IOException | SecurityException exception) {
            assumeTrue(false, "Symbolic links are not available: " + exception.getClass().getSimpleName());
        }
    }

    private void assertOnlyTargetRemains(Path file) throws IOException {
        try (Stream<Path> entries = Files.list(file.getParent())) {
            assertEquals(List.of(file), entries.toList());
        }
    }

    private record Settings(String name, Map<String, String> labels) {
    }
}
