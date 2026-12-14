package io.github.w0nderfu11.projectcontext.core.application.configuration.projects;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ProjectConfigurationStoreTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldLoadRegisteredProjectsFromJson() throws IOException {
        Path directory = tempDir.toRealPath();

        Path first = Files.createDirectory(
                directory.resolve("first-project")
        );

        Path second = Files.createDirectory(
                directory.resolve("second-project")
        );

        Path file = directory.resolve("projects.json");

        String json = """
                {
                  "projects": {
                    "first": "%s",
                    "second": "%s"
                  }
                }
                """.formatted(
                escapeJson(first.toString()),
                escapeJson(second.toString())
        );

        Files.writeString(file, json);

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        assertEquals(
                Map.of(
                        "first", first.toString(),
                        "second", second.toString()
                ),
                store.load().projects()
        );
    }

    @Test
    void shouldSaveStableJsonAndReplaceExistingConfiguration()
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path first = Files.createDirectory(
                directory.resolve("first-project")
        );

        Path second = Files.createDirectory(
                directory.resolve("second-project")
        );

        Path file = directory.resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        ProjectConfiguration initial =
                new ProjectConfiguration(
                        Map.of("first", first.toString())
                );

        ProjectConfiguration replacement =
                new ProjectConfiguration(
                        Map.of(
                                "first", first.toString(),
                                "second", second.toString()
                        )
                );

        store.save(initial);
        assertEquals(initial, store.load());

        store.save(replacement);

        byte[] saved = Files.readAllBytes(file);

        ProjectConfiguration loaded = store.load();

        assertEquals(replacement, loaded);

        store.save(loaded);

        assertArrayEquals(
                saved,
                Files.readAllBytes(file)
        );
    }

    @Test
    void shouldSaveAndLoadEmptyConfiguration() throws IOException {
        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        store.save(ProjectConfiguration.empty());

        assertTrue(Files.isRegularFile(file));

        assertEquals(
                ProjectConfiguration.empty(),
                store.load()
        );
    }

    @Test
    void shouldFailWhenConfigurationFileIsMissing()
            throws IOException {

        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        assertThrows(
                NoSuchFileException.class,
                store::load
        );

        assertFalse(Files.exists(file));
    }

    @Test
    void shouldRejectNullConfigurationOnSave() throws IOException {
        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> store.save(null)
        );

        assertEquals(
                "configuration must not be null",
                exception.getMessage()
        );

        assertFalse(Files.exists(file));
    }

    @Test
    void shouldRejectMalformedAndUnexpectedJsonStructure()
            throws IOException {

        assertInvalidConfigurations(
                "",
                "{",
                "null",
                "[]",
                "{}",
                "{\"projects\": null}",
                "{\"projects\": []}",
                "{\"projects\": {}, \"unknown\": true}",
                "{\"projects\": {}} {}"
        );
    }

    @Test
    void shouldRejectDuplicateJsonPropertiesAndProjectNames()
            throws IOException {

        assertInvalidConfigurations(
                """
                {
                  "projects": {},
                  "projects": {}
                }
                """,
                """
                {
                  "projects": {
                    "first": "first-project",
                    "first": "second-project"
                  }
                }
                """
        );
    }

    @Test
    void shouldRejectInvalidProjectRootTypes() throws IOException {
        assertInvalidConfigurations(
                "{\"projects\": {\"project\": null}}",
                "{\"projects\": {\"project\": true}}",
                "{\"projects\": {\"project\": 17}}",
                "{\"projects\": {\"project\": 1.5}}",
                "{\"projects\": {\"project\": []}}",
                "{\"projects\": {\"project\": {}}}"
        );
    }

    @Test
    void shouldRejectBlankProjectNamesAndRoots() throws IOException {
        String root = escapeJson(
                tempDir.toRealPath().toString()
        );

        assertInvalidConfigurations(
                """
                {
                  "projects": {
                    " ": "%s"
                  }
                }
                """.formatted(root),
                "{\"projects\": {\"project\": \" \"}}"
        );
    }

    @Test
    void shouldRejectRelativeProjectPathOnLoad() throws IOException {
        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        String json = """
                {
                  "projects": {
                    "project": "relative-project"
                  }
                }
                """;

        Files.writeString(file, json);

        IOException exception = assertThrows(
                IOException.class,
                store::load
        );

        assertTrue(
                exception.getMessage().startsWith(
                        "Invalid project configuration:"
                )
        );

        assertInstanceOf(
                IllegalArgumentException.class,
                exception.getCause()
        );

        assertEquals(json, Files.readString(file));
    }

    @Test
    void shouldRejectInvalidPathSyntaxOnLoad() throws IOException {
        assertInvalidConfigurations(
                "{\"projects\": {\"project\": \"invalid\\u0000path\"}}"
        );
    }

    @Test
    void shouldLoadUnavailableProjectRegistrations()
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path missing = directory.resolve("missing-project");

        Path regularFile = Files.createFile(
                directory.resolve("project.txt")
        );

        Path file = directory.resolve("projects.json");

        String json = """
                {
                  "projects": {
                    "missing": "%s",
                    "regular-file": "%s"
                  }
                }
                """.formatted(
                escapeJson(missing.toString()),
                escapeJson(regularFile.toString())
        );

        Files.writeString(file, json);

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        assertEquals(
                new ProjectConfiguration(
                        Map.of(
                                "missing", missing.toString(),
                                "regular-file", regularFile.toString()
                        )
                ),
                store.load()
        );

        assertEquals(json, Files.readString(file));
        assertFalse(Files.exists(missing));
        assertTrue(Files.isRegularFile(regularFile));
    }

    @Test
    void shouldSaveUnavailableProjectRegistrations()
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path missing = directory.resolve("missing-project");

        Path regularFile = Files.createFile(
                directory.resolve("project.txt")
        );

        Path file = directory.resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        ProjectConfiguration configuration =
                new ProjectConfiguration(
                        Map.of(
                                "missing", missing.toString(),
                                "regular-file", regularFile.toString()
                        )
                );

        store.save(configuration);

        assertTrue(Files.isRegularFile(file));
        assertEquals(configuration, store.load());

        assertFalse(Files.exists(missing));
        assertTrue(Files.isRegularFile(regularFile));
    }

    @Test
    void shouldPreserveExistingConfigurationWhenInvalidProjectsAreSaved()
            throws IOException {

        Path directory = tempDir.toRealPath();

        Path project = Files.createDirectory(
                directory.resolve("project")
        );

        Path file = directory.resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        ProjectConfiguration initial =
                new ProjectConfiguration(
                        Map.of("project", project.toString())
                );

        store.save(initial);

        byte[] original = Files.readAllBytes(file);

        for (String root : new String[]{
                "relative-project",
                "invalid\0path"
        }) {
            ProjectConfiguration invalid =
                    new ProjectConfiguration(
                            Map.of("project", root)
                    );

            assertThrows(
                    IllegalArgumentException.class,
                    () -> store.save(invalid)
            );

            assertArrayEquals(
                    original,
                    Files.readAllBytes(file)
            );

            assertEquals(initial, store.load());
        }
    }

    @Test
    void shouldNotCreateConfigurationFileWhenProjectsAreInvalid()
            throws IOException {

        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        ProjectConfiguration invalid =
                new ProjectConfiguration(
                        Map.of("project", "relative-project")
                );

        assertThrows(
                IllegalArgumentException.class,
                () -> store.save(invalid)
        );

        assertFalse(Files.exists(file));
    }

    private void assertInvalidConfigurations(String... configurations)
            throws IOException {

        Path file = tempDir.toRealPath().resolve("projects.json");

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(file);

        for (String json : configurations) {
            Files.writeString(file, json);

            assertThrows(
                    IOException.class,
                    store::load,
                    json
            );

            assertEquals(json, Files.readString(file));
        }
    }

    private String escapeJson(String value) {
        return value.replace("\\", "\\\\")
                .replace("\"", "\\\"");
    }
}