package io.github.w0nderfu11.projectcontext.gui;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationVersion;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import io.github.w0nderfu11.projectcontext.gui.view.MainView;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ProjectContextGuiApplication extends Application {
    private static final Logger log = LoggerFactory.getLogger(ProjectContextGuiApplication.class);

    private static final long GRACE_PERIOD_MS = 30_000;
    private static final long COMPLETION_TIMEOUT_MS = 10_000;

    private final Path configurationDirectory;
    private final long graceMillis;
    private final long shutdownTimeoutMillis;

    private ApplicationService applicationService;
    private BackgroundOperationService backgroundOperationService;
    private String applicationVersion;
    private Exception initializationError;

    private CompletableFuture<Void> shutdownTask;
    private boolean closing;

    public ProjectContextGuiApplication() {
        this(Path.of("config"));
    }

    ProjectContextGuiApplication(Path configurationDirectory) {
        this(configurationDirectory, GRACE_PERIOD_MS, COMPLETION_TIMEOUT_MS);
    }

    ProjectContextGuiApplication(Path configurationDirectory, long graceMillis, long completionMillis) {
        this.configurationDirectory = configurationDirectory;
        this.graceMillis = graceMillis;
        this.shutdownTimeoutMillis = graceMillis + completionMillis;
    }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() {
        try {
            applicationVersion = ApplicationVersion.load();
            applicationService = new ApplicationService(configurationDirectory);
            backgroundOperationService = new BackgroundOperationService();
        } catch (Exception exception) {
            initializationError = exception;
        }
    }

    @Override
    public void start(Stage stage) {
        if (initializationError != null) {
            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.setTitle("Startup Error");
            alert.setHeaderText("Failed to initialize Project Context");
            alert.setContentText(initializationError.getMessage());
            alert.showAndWait();

            Platform.exit();
            return;
        }

        MainView mainView = new MainView(
                applicationService, backgroundOperationService, applicationVersion, getHostServices()::showDocument);

        Scene scene = new Scene(mainView, 960, 640);

        stage.setTitle("Project Context");
        stage.setMinWidth(800);
        stage.setMinHeight(600);
        stage.setScene(scene);

        stage.setOnCloseRequest(event -> {
            event.consume();
            requestShutdown(stage);
        });

        stage.show();
    }

    @Override
    public void stop() throws Exception {
        try {
            beginShutdown().get(shutdownTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw exception;
        } catch (TimeoutException exception) {
            log.error("Shutdown timed out. The server may still be running.", exception);
            throw exception;
        }
    }

    private synchronized CompletableFuture<Void> beginShutdown() {
        if (shutdownTask != null && !shutdownTask.isCompletedExceptionally()) {
            return shutdownTask;
        }

        if (applicationService == null) {
            return CompletableFuture.completedFuture(null);
        }

        CompletableFuture<Void> termination = backgroundOperationService == null
                ? CompletableFuture.completedFuture(null)
                : backgroundOperationService.shutdown(graceMillis);

        shutdownTask = termination.thenRunAsync(
                this::closeResources,
                command -> Thread.ofPlatform()
                        .name("project-context-gui-shutdown")
                        .daemon(false)
                        .start(command));

        return shutdownTask;
    }

    private void requestShutdown(Stage stage) {
        if (closing) {
            return;
        }

        closing = true;
        stage.getScene().getRoot().setDisable(true);
        stage.setTitle("Project Context - Closing...");

        CompletableFuture<Void> shutdown = beginShutdown();

        shutdown.copy()
                .orTimeout(shutdownTimeoutMillis, TimeUnit.MILLISECONDS)
                .exceptionally(exception -> {
                    if (exception instanceof TimeoutException) {
                        Platform.runLater(() -> {
                            if (!shutdown.isDone()) {
                                log.warn("Shutdown timed out. The server may still be running.");
                                stage.setTitle(
                                        "Project Context - Shutdown delayed. "
                                                + "Server may still be running. Waiting for completion.");
                            }
                        });
                    }

                    return null;
                });

        shutdown.whenComplete((result, failure) -> Platform.runLater(() -> finishShutdown(stage, failure)));
    }

    private void finishShutdown(Stage stage, Throwable failure) {
        if (failure == null) {
            Platform.exit();
            return;
        }

        closing = false;
        stage.setTitle("Project Context - Shutdown failed. Close the window to retry.");

        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(stage);
        alert.setTitle("Shutdown Error");
        alert.setHeaderText("The server may still be running. Close the window to retry.");
        alert.setContentText(failure.getMessage());
        alert.show();
    }

    private void closeResources() {
        try {
            applicationService.close();
        } catch (Exception exception) {
            if (exception instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }

            log.error("Failed to shut down Project Context", exception);
            throw new CompletionException(exception);
        }
    }

    ApplicationService getApplicationService() {
        return applicationService;
    }

    Exception getInitializationError() {
        return initializationError;
    }

    BackgroundOperationService getBackgroundOperationService() {
        return backgroundOperationService;
    }
}
