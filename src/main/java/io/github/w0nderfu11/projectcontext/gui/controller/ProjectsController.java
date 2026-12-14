package io.github.w0nderfu11.projectcontext.gui.controller;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import io.github.w0nderfu11.projectcontext.gui.view.ProjectsView;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public final class ProjectsController {

    private record ProjectInput(String name, String root) {
    }

    private record ProjectsSnapshot(
            Map<String, String> projects,
            boolean restartRequired
    ) {
    }

    private static final Logger log =
            LoggerFactory.getLogger(ProjectsController.class);

    private final ProjectsView view;
    private final ApplicationService applicationService;
    private final BackgroundOperationService backgroundService;
    private final Consumer<Boolean> restartRequiredConsumer;

    public ProjectsController(
            ProjectsView view,
            ApplicationService applicationService,
            BackgroundOperationService backgroundService,
            Consumer<Boolean> restartRequiredConsumer
    ) {
        this.view = view;
        this.applicationService = applicationService;
        this.backgroundService = backgroundService;
        this.restartRequiredConsumer = restartRequiredConsumer;

        view.setActions(
                this::addProject,
                this::removeProject,
                this::loadProjects
        );

        backgroundService.busyProperty().addListener(
                (observable, oldValue, newValue) ->
                        view.setBusy(newValue)
        );

        view.setBusy(backgroundService.isBusy());
    }

    public void loadProjects() {
        execute(
                view::showLoading,
                this::readProjects,
                "Failed to load projects"
        );
    }

    private void addProject() {
        if (backgroundService.isBusy()) {
            return;
        }

        Optional<ProjectInput> result = showAddDialog();

        if (result.isEmpty()) {
            return;
        }

        ProjectInput input = result.get();

        execute(
                view::showAdding,
                () -> {
                    applicationService.addProject(
                            input.name(),
                            Path.of(input.root())
                    );

                    return reloadAfterChange();
                },
                "Failed to add project or refresh the list"
        );
    }

    private void removeProject() {
        if (backgroundService.isBusy()) {
            return;
        }

        Map.Entry<String, String> selected =
                view.getSelectedProject();

        if (selected == null) {
            return;
        }

        String name = selected.getKey();

        Alert confirmation = new Alert(
                Alert.AlertType.CONFIRMATION
        );

        configureDialog(confirmation);

        confirmation.setTitle("Remove Project");
        confirmation.setHeaderText("Remove project: " + name + "?");

        confirmation.setContentText(
                """
                        Only the project registration will be removed. \
                        Files and directories will not be deleted.

                        If the server is running, the change requires \
                        a restart to take effect."""
        );

        ButtonType remove = new ButtonType(
                "Remove",
                ButtonBar.ButtonData.OK_DONE
        );

        confirmation.getButtonTypes().setAll(
                ButtonType.CANCEL,
                remove
        );

        if (confirmation.showAndWait()
                .orElse(ButtonType.CANCEL) != remove) {
            return;
        }

        execute(
                view::showRemoving,
                () -> {
                    applicationService.removeProject(name);

                    return reloadAfterChange();
                },
                "Failed to remove project or refresh the list"
        );
    }

    private Optional<ProjectInput> showAddDialog() {
        Dialog<ProjectInput> dialog = new Dialog<>();

        configureDialog(dialog);

        dialog.setTitle("Add Project");
        dialog.setHeaderText("Register a new project");

        dialog.getDialogPane().setPrefWidth(540);

        Label nameLabel = new Label("Project name");
        TextField nameField = new TextField();

        nameField.setPromptText("my-project");

        Label rootLabel = new Label("Root directory");
        TextField rootField = new TextField();

        rootField.setPromptText("Select or enter a directory");

        Button browseButton = createBrowseButton(
                dialog,
                rootField,
                nameField
        );

        HBox.setHgrow(rootField, Priority.ALWAYS);

        HBox rootRow = new HBox(
                8,
                rootField,
                browseButton
        );

        rootRow.setAlignment(Pos.CENTER_LEFT);

        Label description = new Label(
                "If the server is running, changes will be "
                        + "applied after restarting it."
        );

        description.getStyleClass().add("dialog-description");
        description.setWrapText(true);

        VBox content = new VBox(
                14,
                new VBox(6, nameLabel, nameField),
                new VBox(6, rootLabel, rootRow),
                description
        );

        content.getStyleClass().add("dialog-form");

        dialog.getDialogPane().setContent(content);

        ButtonType add = new ButtonType(
                "Add Project",
                ButtonBar.ButtonData.OK_DONE
        );

        dialog.getDialogPane().getButtonTypes().setAll(
                ButtonType.CANCEL,
                add
        );

        dialog.getDialogPane()
                .lookupButton(add)
                .disableProperty()
                .bind(Bindings.createBooleanBinding(
                        () -> isBlank(nameField.getText())
                                || isBlank(rootField.getText()),
                        nameField.textProperty(),
                        rootField.textProperty()
                ));

        dialog.setResultConverter(button ->
                button == add
                        ? new ProjectInput(
                        nameField.getText().strip(),
                        rootField.getText()
                )
                        : null
        );

        return dialog.showAndWait();
    }

    private static Button createBrowseButton(
            Dialog<ProjectInput> dialog,
            TextField rootField,
            TextField nameField
    ) {
        Button browseButton = new Button("Browse");

        browseButton.setOnAction(event -> {
            DirectoryChooser chooser = new DirectoryChooser();

            chooser.setTitle("Select Project Directory");

            File directory = chooser.showDialog(
                    dialog.getDialogPane()
                            .getScene()
                            .getWindow()
            );

            if (directory != null) {
                rootField.setText(directory.getAbsolutePath());

                if (isBlank(nameField.getText())) {
                    nameField.setText(directory.getName());
                }
            }
        });

        return browseButton;
    }

    private static boolean isBlank(String value) {
        return value == null || value.codePoints().allMatch(
                character -> Character.isWhitespace(character)
                        || Character.isSpaceChar(character)
        );
    }

    private ProjectsSnapshot readProjects() throws IOException {
        ApplicationConfiguration configuration =
                applicationService.getConfiguration();

        boolean restartRequired = applicationService
                .getActiveConfiguration()
                .map(active -> !active.equals(configuration))
                .orElse(false);

        return new ProjectsSnapshot(
                configuration.projects().projects(),
                restartRequired
        );
    }

    private ProjectsSnapshot reloadAfterChange()
            throws IOException {

        try {
            return readProjects();
        } catch (Exception exception) {
            throw new IOException(
                    "The configuration was saved, but the project list "
                            + "could not be reloaded. Use Refresh to retry.",
                    exception
            );
        }
    }

    private void execute(
            Runnable showOperation,
            Callable<ProjectsSnapshot> operation,
            String errorMessage
    ) {
        if (backgroundService.isBusy()) {
            return;
        }

        showOperation.run();

        boolean accepted = backgroundService.execute(
                operation,
                result -> {
                    view.showProjects(result.projects());

                    restartRequiredConsumer.accept(
                            result.restartRequired()
                    );
                },
                failure -> {
                    log.error(errorMessage, failure);

                    String message = failure.getMessage() != null
                            ? failure.getMessage()
                            : failure.getClass().getSimpleName();

                    view.showError(errorMessage + ": " + message);
                }
        );

        if (!accepted) {
            view.showError("Unable to start project operation");
        }
    }

    private void configureDialog(Dialog<?> dialog) {
        Scene scene = view.getScene();

        dialog.initOwner(scene.getWindow());

        DialogPane dialogPane = dialog.getDialogPane();

        dialogPane.getStylesheets().addAll(
                scene.getRoot().getStylesheets()
        );

        dialogPane.getStyleClass().add("app-dialog");
        dialogPane.setMinWidth(400);
    }
}