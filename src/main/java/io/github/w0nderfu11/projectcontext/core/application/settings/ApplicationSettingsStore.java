package io.github.w0nderfu11.projectcontext.core.application.settings;

import io.github.w0nderfu11.projectcontext.core.infrastructure.configuration.JsonConfigurationStore;

import java.io.IOException;
import java.nio.file.Path;

public final class ApplicationSettingsStore {

    private final JsonConfigurationStore<ApplicationSettings> configurationStore;

    public ApplicationSettingsStore(Path configurationPath) {
        this.configurationStore = new JsonConfigurationStore<>(
                configurationPath,
                ApplicationSettings.class,
                "Application settings"
        );
    }

    public ApplicationSettings load() throws IOException {
        return configurationStore.load();
    }

    public void save(ApplicationSettings settings) throws IOException {
        configurationStore.save(settings);
    }
}