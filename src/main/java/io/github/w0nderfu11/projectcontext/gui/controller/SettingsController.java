package io.github.w0nderfu11.projectcontext.gui.controller;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import io.github.w0nderfu11.projectcontext.gui.view.SettingsView;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public final class SettingsController {

    private record SettingsSnapshot(
            int port,
            boolean restartRequired
    ) {
    }

    private static final class SettingsReloadException
            extends IOException {

        private SettingsReloadException(Throwable cause) {
            super(
                    "The settings were saved, but the configuration "
                            + "could not be reloaded. Reopen the tab to retry.",
                    cause
            );
        }
    }

    private static final Logger log =
            LoggerFactory.getLogger(SettingsController.class);

    private final SettingsView view;
    private final ApplicationService applicationService;
    private final BackgroundOperationService backgroundService;
    private final Consumer<Boolean> restartRequiredConsumer;

    private boolean refreshPending;

    public SettingsController(
            SettingsView view,
            ApplicationService applicationService,
            BackgroundOperationService backgroundService,
            Consumer<Boolean> restartRequiredConsumer
    ) {
        this.view = view;
        this.applicationService = applicationService;
        this.backgroundService = backgroundService;
        this.restartRequiredConsumer = restartRequiredConsumer;

        view.setSaveAction(this::saveSettings);

        backgroundService.busyProperty().addListener(
                (observable, oldValue, newValue) -> {
                    view.setBusy(newValue);

                    if (!newValue && refreshPending) {
                        Platform.runLater(this::loadIfPending);
                    }
                }
        );

        view.setBusy(backgroundService.isBusy());
    }

    public void setSelected(boolean selected) {
        refreshPending = selected;

        if (selected) {
            view.showLoading();
            loadIfPending();
        }
    }

    private void loadIfPending() {
        if (!refreshPending || backgroundService.isBusy()) {
            return;
        }

        refreshPending = false;

        execute(
                view::showLoading,
                this::readSettings,
                view::showSettings,
                "Failed to load settings"
        );
    }

    private void saveSettings(int port) {
        if (refreshPending
                || backgroundService.isBusy()
                || !view.canSave()) {

            return;
        }

        execute(
                view::showSaving,
                () -> {
                    applicationService.updatePort(port);

                    return reloadAfterSave();
                },
                view::showSaved,
                "Failed to save settings"
        );
    }

    private SettingsSnapshot readSettings()
            throws IOException {

        ApplicationConfiguration configuration =
                applicationService.getConfiguration();

        boolean restartRequired = applicationService
                .getActiveConfiguration()
                .map(active -> !active.equals(configuration))
                .orElse(false);

        return new SettingsSnapshot(
                configuration.settings().port(),
                restartRequired
        );
    }

    private SettingsSnapshot reloadAfterSave()
            throws IOException {

        try {
            return readSettings();

        } catch (Exception exception) {
            throw new SettingsReloadException(exception);
        }
    }

    private void execute(
            Runnable showOperation,
            Callable<SettingsSnapshot> operation,
            Consumer<Integer> showResult,
            String errorMessage
    ) {
        if (backgroundService.isBusy()) {
            return;
        }

        showOperation.run();

        boolean accepted = backgroundService.execute(
                operation,
                result -> {
                    showResult.accept(result.port());

                    restartRequiredConsumer.accept(
                            result.restartRequired()
                    );
                },
                failure -> {
                    log.error(errorMessage, failure);

                    if (failure instanceof SettingsReloadException) {
                        view.invalidateConfiguration();

                        if (applicationService.getServerState()
                                == ServerState.RUNNING) {

                            restartRequiredConsumer.accept(true);
                        }

                        view.showError(failure.getMessage());

                        return;
                    }

                    String message = failure.getMessage() != null
                            ? failure.getMessage()
                            : failure.getClass().getSimpleName();

                    view.showError(
                            errorMessage + ": " + message
                    );
                }
        );

        if (!accepted) {
            view.showError(
                    "Unable to start settings operation"
            );
        }
    }
}