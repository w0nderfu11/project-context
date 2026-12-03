package io.github.w0nderfu11.projectcontext;

import io.github.w0nderfu11.projectcontext.core.server.ServerLifecycleService;

import java.nio.file.Path;

public final class ProjectContextApplication {

    private static final int DEFAULT_PORT = 8765;

    public static void main(String[] args) throws Exception {
        Path configurationDirectory = Path.of("config");

        try (ServerLifecycleService server =
                     new ServerLifecycleService(configurationDirectory)) {

            server.start(DEFAULT_PORT);
            server.join();
        }
    }
}