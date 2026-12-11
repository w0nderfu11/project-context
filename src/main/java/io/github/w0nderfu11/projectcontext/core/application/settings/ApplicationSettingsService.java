package io.github.w0nderfu11.projectcontext.core.application.settings;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.util.Objects;

public final class ApplicationSettingsService {

    private final ApplicationSettingsStore store;
    private ApplicationSettings settings;

    public ApplicationSettingsService(
            ApplicationSettingsStore store
    ) throws IOException {
        this.store = Objects.requireNonNull(
                store,
                "store must not be null"
        );

        this.settings = loadSettings();
    }

    public synchronized ApplicationSettings getSettings() {
        return settings;
    }

    public synchronized void updatePort(int port)
            throws IOException {

        ApplicationSettings proposedSettings =
                new ApplicationSettings(port);

        store.save(proposedSettings);
        settings = proposedSettings;
    }

    private ApplicationSettings loadSettings()
            throws IOException {

        try {
            return store.load();

        } catch (NoSuchFileException e) {
            ApplicationSettings defaultSettings =
                    ApplicationSettings.defaults();

            store.save(defaultSettings);
            return defaultSettings;
        }
    }
}