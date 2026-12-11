package io.github.w0nderfu11.projectcontext.core;

import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettingsService;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettingsStore;
import io.github.w0nderfu11.projectcontext.core.server.ServerLifecycleService;

import java.nio.file.Path;

public final class ProjectContextApplication {

    public static void main(String[] args) throws Exception {
        Path configurationDirectory = Path.of("config");

        ApplicationSettingsStore settingsStore =
                new ApplicationSettingsStore(
                        configurationDirectory.resolve("settings.json")
                );

        ApplicationSettingsService settingsService =
                new ApplicationSettingsService(settingsStore);

        try (ServerLifecycleService server =
                     new ServerLifecycleService(configurationDirectory)) {
            server.start(settingsService.getSettings().port());
            server.join();
        }
    }
}