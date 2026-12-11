package io.github.w0nderfu11.projectcontext.core.application;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

public final class ApplicationVersion {

    private static final String VERSION_RESOURCE =
            "/project-context.properties";

    private static final String VERSION_PROPERTY =
            "project.version";

    private ApplicationVersion() {
    }

    public static String load() {
        Properties properties = new Properties();

        try (InputStream input = ApplicationVersion.class
                .getResourceAsStream(VERSION_RESOURCE)) {

            if (input == null) {
                throw new IllegalStateException(
                        "Project version resource not found: "
                                + VERSION_RESOURCE
                );
            }

            properties.load(input);

        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Failed to load project version",
                    exception
            );
        }

        String version = properties.getProperty(VERSION_PROPERTY);

        if (version == null || version.isBlank()) {
            throw new IllegalStateException(
                    "Project version is missing or blank"
            );
        }

        return version;
    }
}