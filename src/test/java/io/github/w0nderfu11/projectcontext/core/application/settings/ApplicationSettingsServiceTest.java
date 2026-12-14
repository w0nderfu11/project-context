package io.github.w0nderfu11.projectcontext.core.application.settings;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApplicationSettingsServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadExistingSettings() throws IOException {
        Path file = settingsPath();

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        ApplicationSettings settings =
                new ApplicationSettings(9000);

        store.save(settings);

        ApplicationSettingsService service =
                new ApplicationSettingsService(store);

        assertEquals(settings, service.getSettings());
    }

    @Test
    void shouldCreateDefaultSettingsWhenFileIsMissing()
            throws IOException {

        Path file = settingsPath();

        assertFalse(Files.exists(file));

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        ApplicationSettingsService service =
                new ApplicationSettingsService(store);

        assertTrue(Files.isRegularFile(file));

        assertEquals(
                ApplicationSettings.defaults(),
                service.getSettings()
        );

        assertEquals(
                ApplicationSettings.defaults(),
                store.load()
        );
    }

    @Test
    void shouldRejectMalformedSettingsWithoutReplacingFile()
            throws IOException {

        Path file = settingsPath();

        Files.writeString(file, "{");

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        assertThrows(
                IOException.class,
                () -> new ApplicationSettingsService(store)
        );

        assertEquals("{", Files.readString(file));
    }

    @Test
    void shouldRejectInvalidPortWithoutReplacingFile()
            throws IOException {

        Path file = settingsPath();

        String json = "{\"port\": 0}";

        Files.writeString(file, json);

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        assertThrows(
                IOException.class,
                () -> new ApplicationSettingsService(store)
        );

        assertEquals(json, Files.readString(file));
    }

    @Test
    void shouldUpdateAndPersistPort() throws IOException {
        Path file = settingsPath();

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        ApplicationSettingsService service =
                new ApplicationSettingsService(store);

        service.updatePort(9000);

        ApplicationSettings expected =
                new ApplicationSettings(9000);

        assertEquals(expected, service.getSettings());
        assertEquals(expected, store.load());

        ApplicationSettingsService reloadedService =
                new ApplicationSettingsService(
                        new ApplicationSettingsStore(file)
                );

        assertEquals(
                expected,
                reloadedService.getSettings()
        );
    }

    @Test
    void shouldPreserveSettingsWhenInvalidPortIsProvided()
            throws IOException {

        Path file = settingsPath();

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        ApplicationSettingsService service =
                new ApplicationSettingsService(store);

        byte[] original = Files.readAllBytes(file);

        for (int port : new int[]{0, -1, 65536}) {
            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.updatePort(port)
            );

            assertEquals(
                    ApplicationSettings.defaults(),
                    service.getSettings()
            );

            assertArrayEquals(
                    original,
                    Files.readAllBytes(file)
            );
        }
    }

    @Test
    void shouldPreserveCurrentSettingsWhenSaveFails()
            throws IOException {

        Path file = settingsPath();

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(file);

        ApplicationSettingsService service =
                new ApplicationSettingsService(store);

        Files.delete(file);
        Files.createDirectory(file);

        assertThrows(
                IOException.class,
                () -> service.updatePort(9000)
        );

        assertEquals(
                ApplicationSettings.defaults(),
                service.getSettings()
        );

        assertTrue(Files.isDirectory(file));
    }

    @Test
    void shouldFailWhenConfigurationDirectoryIsMissing()
            throws IOException {

        Path directory =
                tempDir.toRealPath().resolve("missing");

        ApplicationSettingsStore store =
                new ApplicationSettingsStore(
                        directory.resolve("settings.json")
                );

        assertThrows(
                NoSuchFileException.class,
                () -> new ApplicationSettingsService(store)
        );

        assertFalse(Files.exists(directory));
    }

    @Test
    void shouldRejectNullStore() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ApplicationSettingsService(null)
        );

        assertEquals(
                "store must not be null",
                exception.getMessage()
        );
    }

    private Path settingsPath() throws IOException {
        return tempDir.toRealPath().resolve("settings.json");
    }
}