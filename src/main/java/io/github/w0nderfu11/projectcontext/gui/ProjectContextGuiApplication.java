package io.github.w0nderfu11.projectcontext.gui;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationVersion;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import io.github.w0nderfu11.projectcontext.gui.view.MainView;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class ProjectContextGuiApplication extends Application {

    private static final Logger log =
            LoggerFactory.getLogger(ProjectContextGuiApplication.class);

    private final Path configurationDirectory;
    private ApplicationService applicationService;
    private BackgroundOperationService backgroundOperationService;
    private String applicationVersion;
    private Exception initializationError;

    private boolean closing;
    private boolean shutdownFailureReported;

    private final FutureTask<Void> shutdownTask =
            new FutureTask<>(() -> {
                closeResources();
                return null;
            });

    public ProjectContextGuiApplication() {
        this(Path.of("config"));
    }

    ProjectContextGuiApplication(Path configurationDirectory) {
        this.configurationDirectory = configurationDirectory;
    }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void init() {
        try {
            applicationVersion = ApplicationVersion.load();

            applicationService = new ApplicationService(
                    configurationDirectory
            );

            backgroundOperationService =
                    new BackgroundOperationService();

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
                applicationService,
                backgroundOperationService,
                applicationVersion,
                getHostServices()::showDocument
        );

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
        shutdownTask.run();

        try {
            shutdownTask.get();
        } catch (ExecutionException exception) {
            if (!shutdownFailureReported) {
                throw exception;
            }
        }
    }

    private void requestShutdown(Stage stage) {
        if (closing) {
            return;
        }

        closing = true;
        backgroundOperationService.shutdown();

        stage.getScene().getRoot().setDisable(true);
        stage.setTitle("Project Context - Closing...");

        Thread.ofPlatform()
                .name("project-context-gui-shutdown")
                .daemon(false)
                .start(() -> {
                    shutdownTask.run();

                    Platform.runLater(() ->
                            finishShutdown(stage)
                    );
                });
    }

    private void finishShutdown(Stage stage) {
        try {
            shutdownTask.get();

        } catch (ExecutionException exception) {
            Throwable failure = exception.getCause();

            log.error("Failed to shut down Project Context", failure);

            shutdownFailureReported = true;

            Alert alert = new Alert(Alert.AlertType.ERROR);
            alert.initOwner(stage);
            alert.setTitle("Shutdown Error");
            alert.setHeaderText("Failed to shut down Project Context");
            alert.setContentText(failure.getMessage());
            alert.showAndWait();

        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            log.error("Shutdown was interrupted", exception);

        } finally {
            Platform.exit();
        }
    }

    private void closeResources() throws Exception {
        if (backgroundOperationService != null) {
            backgroundOperationService.shutdown();

            while (!backgroundOperationService.awaitTermination(
                    30,
                    TimeUnit.SECONDS
            )) {
                log.warn("Waiting for background operations to finish");
            }
        }

        if (applicationService != null) {
            applicationService.close();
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