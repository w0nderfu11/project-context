package io.github.w0nderfu11.projectcontext.core.application.settings;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ApplicationSettingsStoreTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldLoadSettingsFromJson() throws IOException {
        Path file = settingsPath();

        Files.writeString(file,
                """
                {
                  "port": 9000
                }
                """);

        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        assertEquals(new ApplicationSettings(9000), store.load());
    }

    @Test
    void shouldLoadMinimumAndMaximumPorts() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        Files.writeString(file, "{\"port\": 1}");

        assertEquals(new ApplicationSettings(1), store.load());

        Files.writeString(file, "{\"port\": 65535}");

        assertEquals(new ApplicationSettings(65535), store.load());
    }

    @Test
    void shouldSaveAndLoadSettings() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);
        ApplicationSettings settings = ApplicationSettings.defaults();

        store.save(settings);

        assertTrue(Files.isRegularFile(file));
        assertEquals(settings, store.load());
    }

    @Test
    void shouldReplaceExistingSettings() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        store.save(ApplicationSettings.defaults());

        ApplicationSettings replacement = new ApplicationSettings(9000);

        store.save(replacement);

        assertEquals(replacement, store.load());
    }

    @Test
    void shouldSaveStableJson() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        store.save(ApplicationSettings.defaults());

        byte[] original = Files.readAllBytes(file);

        store.save(store.load());

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void shouldFailWhenSettingsFileIsMissing() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        assertThrows(NoSuchFileException.class, store::load);

        assertFalse(Files.exists(file));
    }

    @Test
    void shouldRejectNullSettingsOnSave() throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        store.save(ApplicationSettings.defaults());

        byte[] original = Files.readAllBytes(file);

        NullPointerException exception = assertThrows(NullPointerException.class, () -> store.save(null));

        assertEquals("configuration must not be null", exception.getMessage());

        assertArrayEquals(original, Files.readAllBytes(file));
    }

    @Test
    void shouldRejectMalformedAndUnexpectedJsonStructure() throws IOException {
        assertInvalidSettings("", "{", "null", "[]", "{}", "{\"port\": null}", "{\"port\": true}", "{\"port\": []}",
                "{\"port\": {}}", "{\"port\": 8765, \"unknown\": true}", "{\"port\": 8765, \"port\": 9000}",
                "{\"port\": 8765} {}");
    }

    @Test
    void shouldRejectNonIntegerPortValues() throws IOException {
        assertInvalidSettings("{\"port\": \"8765\"}", "{\"port\": \"\"}", "{\"port\": 8765.9}", "{\"port\": 8765.0}",
                "{\"port\": 8.765e3}", "{\"port\": false}");
    }

    @Test
    void shouldRejectInvalidPortsOnLoad() throws IOException {
        assertInvalidSettings("{\"port\": 0}", "{\"port\": -1}", "{\"port\": 65536}", "{\"port\": 2147483648}");
    }

    private void assertInvalidSettings(String... configurations) throws IOException {
        Path file = settingsPath();
        ApplicationSettingsStore store = new ApplicationSettingsStore(file);

        for (String json : configurations) {
            Files.writeString(file, json);

            assertThrows(IOException.class, store::load, json);

            assertEquals(json, Files.readString(file));
        }
    }

    private Path settingsPath() throws IOException {
        return tempDir.toRealPath().resolve("settings.json");
    }
}
