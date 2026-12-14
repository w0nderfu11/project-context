package io.github.w0nderfu11.projectcontext.core.application.settings;

public record ApplicationSettings(int port) {

    private static final int DEFAULT_PORT = 8765;

    public ApplicationSettings {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException(
                    "port must be between 1 and 65535"
            );
        }
    }

    public static ApplicationSettings defaults() {
        return new ApplicationSettings(DEFAULT_PORT);
    }
}