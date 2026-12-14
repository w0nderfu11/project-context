package io.github.w0nderfu11.projectcontext.gui.controller;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

public final class ServerController {

    public enum Operation {
        START,
        STOP,
        RESTART
    }

    public record Snapshot(
            ServerState state,
            int localPort,
            boolean busy,
            Operation operation,
            boolean restartRequired
    ) {
    }

    private static final Logger log =
            LoggerFactory.getLogger(ServerController.class);

    private final ApplicationService applicationService;
    private final BackgroundOperationService backgroundService;
    private final Supplier<Scene> sceneSupplier;

    private final ReadOnlyObjectWrapper<Snapshot> snapshot =
            new ReadOnlyObjectWrapper<>();

    private Operation activeOperation;
    private boolean restartRequired;

    public ServerController(
            ApplicationService applicationService,
            BackgroundOperationService backgroundService,
            Supplier<Scene> sceneSupplier
    ) {
        this.applicationService = applicationService;
        this.backgroundService = backgroundService;
        this.sceneSupplier = sceneSupplier;

        backgroundService.busyProperty().addListener(
                (observable, oldValue, newValue) -> refresh()
        );

        refresh();
    }

    public ReadOnlyObjectProperty<Snapshot> snapshotProperty() {
        return snapshot.getReadOnlyProperty();
    }

    public void setRestartRequired(boolean required) {
        restartRequired = required;
        refresh();
    }

    public void startServer() {
        execute(Operation.START, () -> {
            applicationService.startServer();
            return null;
        });
    }

    public void stopServer() {
        execute(Operation.STOP, () -> {
            applicationService.stopServer();
            return null;
        });
    }

    public void restartServer() {
        if (backgroundService.isBusy()) {
            return;
        }

        Alert confirmation = new Alert(
                Alert.AlertType.CONFIRMATION
        );

        configureDialog(confirmation);

        confirmation.setTitle("Restart Server");
        confirmation.setHeaderText("Restart MCP server?");

        confirmation.setContentText(
                "Active MCP sessions will be disconnected."
        );

        ButtonType restart = new ButtonType(
                "Restart",
                ButtonBar.ButtonData.OK_DONE
        );

        confirmation.getButtonTypes().setAll(
                ButtonType.CANCEL,
                restart
        );

        if (confirmation.showAndWait()
                .orElse(ButtonType.CANCEL) != restart) {
            return;
        }

        execute(Operation.RESTART, () -> {
            applicationService.restartServer();
            return null;
        });
    }

    private void execute(
            Operation operation,
            Callable<Void> task
    ) {
        if (backgroundService.isBusy()) {
            return;
        }

        activeOperation = operation;

        boolean accepted = backgroundService.execute(
                task,
                result -> restartRequired = false,
                failure -> showError(operation, failure)
        );

        if (!accepted) {
            activeOperation = null;
            refresh();
        }
    }

    private void refresh() {
        boolean busy = backgroundService.isBusy();
        ServerState state = applicationService.getServerState();

        if (!busy) {
            activeOperation = null;

            if (state != ServerState.RUNNING) {
                restartRequired = false;
            }
        }

        boolean showRestartRequired =
                restartRequired
                        && state == ServerState.RUNNING
                        && activeOperation == null;

        snapshot.set(new Snapshot(
                state,
                applicationService.getLocalPort(),
                busy,
                activeOperation,
                showRestartRequired
        ));
    }

    private void configureDialog(Alert alert) {
        Scene scene = sceneSupplier.get();

        alert.initOwner(scene.getWindow());

        DialogPane dialogPane = alert.getDialogPane();

        dialogPane.getStylesheets().addAll(
                scene.getRoot().getStylesheets()
        );

        dialogPane.getStyleClass().add("app-dialog");
        dialogPane.setMinWidth(400);
    }

    private void showError(
            Operation operation,
            Throwable failure
    ) {
        log.error("Server operation failed: {}", operation, failure);

        Alert alert = new Alert(Alert.AlertType.ERROR);

        configureDialog(alert);

        alert.setTitle("Server Error");

        alert.setHeaderText(switch (operation) {
            case START -> "Failed to start server";
            case STOP -> "Failed to stop server";
            case RESTART -> "Failed to restart server";
        });

        alert.setContentText(
                failure.getMessage() != null
                        ? failure.getMessage()
                        : failure.getClass().getSimpleName()
        );

        alert.show();
    }
}