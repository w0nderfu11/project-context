package io.github.w0nderfu11.projectcontext.gui.controller;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.security.PolicyScope;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import io.github.w0nderfu11.projectcontext.gui.view.AccessPolicyView;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;

public final class AccessPolicyController {

    private record PolicySnapshot(
            ApplicationConfiguration configuration,
            boolean restartRequired
    ) {
    }

    private static final class PolicyReloadException
            extends IOException {

        private PolicyReloadException(Throwable cause) {
            super(
                    "The configuration was saved, but the access policy "
                            + "could not be reloaded. Reopen the tab to retry.",
                    cause
            );
        }
    }

    private static final Logger log =
            LoggerFactory.getLogger(AccessPolicyController.class);

    private final AccessPolicyView view;
    private final ApplicationService applicationService;
    private final BackgroundOperationService backgroundService;
    private final Consumer<Boolean> restartRequiredConsumer;

    private boolean refreshPending;

    public AccessPolicyController(
            AccessPolicyView view,
            ApplicationService applicationService,
            BackgroundOperationService backgroundService,
            Consumer<Boolean> restartRequiredConsumer
    ) {
        this.view = view;
        this.applicationService = applicationService;
        this.backgroundService = backgroundService;
        this.restartRequiredConsumer = restartRequiredConsumer;

        view.setActions(
                this::addRule,
                this::removeRule
        );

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
                this::readPolicy,
                "Failed to load access policy"
        );
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    private boolean canEditRules() {
        return !refreshPending
                && !backgroundService.isBusy()
                && view.canEditRules();
    }

    private void addRule(RuleType type) {
        if (!canEditRules()) {
            return;
        }

        String projectName = view.getSelectedProjectName();

        PolicyScope scope = projectName == null
                ? PolicyScope.GLOBAL
                : PolicyScope.PROJECT;

        Optional<String> result = showAddDialog(
                type,
                projectName
        );

        if (result.isEmpty() || !canEditRules()) {
            return;
        }

        String value = result.get();

        execute(
                view::showAdding,
                () -> {
                    applicationService.addRule(
                            scope,
                            projectName,
                            type,
                            value
                    );

                    return reloadAfterChange();
                },
                "Failed to add exclusion rule"
        );
    }

    private void removeRule(
            RuleType type,
            String value
    ) {
        if (!canEditRules()) {
            return;
        }

        String projectName = view.getSelectedProjectName();

        PolicyScope scope = projectName == null
                ? PolicyScope.GLOBAL
                : PolicyScope.PROJECT;

        Alert confirmation = new Alert(
                Alert.AlertType.CONFIRMATION
        );

        configureDialog(confirmation);

        confirmation.setTitle("Remove Rule");
        confirmation.setHeaderText("Remove exclusion rule?");

        confirmation.setContentText(
                "Scope: " + scopeName(projectName)
                        + "\nRule type: " + ruleTypeName(type)
                        + "\nValue: " + value
                        + "\n\nRemoving this rule may allow access "
                        + "to previously excluded files or directories."
                        + "\n\nIf the server is running, the change "
                        + "requires a restart to take effect."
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
                .orElse(ButtonType.CANCEL) != remove
                || !canEditRules()) {
            return;
        }

        execute(
                view::showRemoving,
                () -> {
                    applicationService.removeRule(
                            scope,
                            projectName,
                            type,
                            value
                    );

                    return reloadAfterChange();
                },
                "Failed to remove exclusion rule"
        );
    }

    private Optional<String> showAddDialog(
            RuleType type,
            String projectName
    ) {
        Dialog<String> dialog = new Dialog<>();

        configureDialog(dialog);

        dialog.setTitle("Add Rule");
        dialog.setHeaderText("Add exclusion rule");

        dialog.getDialogPane().setPrefWidth(480);

        Label scopeLabel = new Label(
                "Scope: " + scopeName(projectName)
        );

        scopeLabel.getStyleClass().add("dialog-description");
        scopeLabel.setWrapText(true);

        Label valueLabel = new Label(ruleTypeName(type));

        TextField valueField = new TextField();
        valueField.setPromptText(ruleExample(type));

        Label description = new Label(
                "If the server is running, changes will be "
                        + "applied after restarting it."
        );

        description.getStyleClass().add("dialog-description");
        description.setWrapText(true);

        VBox content = new VBox(
                14,
                scopeLabel,
                new VBox(6, valueLabel, valueField),
                description
        );

        content.getStyleClass().add("dialog-form");

        dialog.getDialogPane().setContent(content);

        ButtonType add = new ButtonType(
                "Add Rule",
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
                        () -> isBlank(valueField.getText()),
                        valueField.textProperty()
                ));

        dialog.setResultConverter(button ->
                button == add
                        ? valueField.getText()
                        : null
        );

        return dialog.showAndWait();
    }

    private static String scopeName(String projectName) {
        return projectName == null
                ? "Global"
                : "Project: " + projectName;
    }

    private static String ruleTypeName(RuleType type) {
        return switch (type) {
            case FILE_NAME -> "File name";
            case EXTENSION -> "Extension";
            case FILE_PATH -> "File path";
            case DIRECTORY_PATH -> "Directory path";
        };
    }

    private static String ruleExample(RuleType type) {
        return switch (type) {
            case FILE_NAME -> "secrets.json";
            case EXTENSION -> ".env";
            case FILE_PATH -> "config/secrets.json";
            case DIRECTORY_PATH -> "src/test";
        };
    }

    private static boolean isBlank(String value) {
        return value == null || value.codePoints().allMatch(
                character -> Character.isWhitespace(character)
                        || Character.isSpaceChar(character)
        );
    }

    private PolicySnapshot readPolicy() throws IOException {
        ApplicationConfiguration configuration =
                applicationService.getConfiguration();

        boolean restartRequired = applicationService
                .getActiveConfiguration()
                .map(active -> !active.equals(configuration))
                .orElse(false);

        return new PolicySnapshot(
                configuration,
                restartRequired
        );
    }

    private PolicySnapshot reloadAfterChange()
            throws IOException {

        try {
            return readPolicy();
        } catch (Exception exception) {
            throw new PolicyReloadException(exception);
        }
    }

    private void execute(
            Runnable showOperation,
            Callable<PolicySnapshot> operation,
            String errorMessage
    ) {
        if (backgroundService.isBusy()) {
            return;
        }

        showOperation.run();

        boolean accepted = backgroundService.execute(
                operation,
                result -> {
                    ApplicationConfiguration configuration =
                            result.configuration();

                    view.showConfiguration(
                            configuration.projects().projects().keySet(),
                            configuration.policy()
                    );

                    restartRequiredConsumer.accept(
                            result.restartRequired()
                    );
                },
                failure -> {
                    log.error(errorMessage, failure);

                    if (failure instanceof PolicyReloadException) {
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

                    view.showError(errorMessage + ": " + message);
                }
        );

        if (!accepted) {
            view.showError(
                    "Unable to start access policy operation"
            );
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