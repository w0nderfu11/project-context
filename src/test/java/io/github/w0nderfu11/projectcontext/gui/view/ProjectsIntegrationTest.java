package io.github.w0nderfu11.projectcontext.gui.view;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import java.io.File;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class ProjectsIntegrationTest {
    @TempDir
    Path tempDir;

    private ApplicationService applicationService;
    private BackgroundOperationService backgroundService;

    private Stage stage;
    private MainView mainView;
    private ProjectsView projectsView;
    private ServerPanel serverPanel;

    private Path additionalProject;

    @BeforeEach
    void setUp() throws Exception {
        Path root = tempDir.toRealPath();
        applicationService = new ApplicationService(root.resolve("config"));
        backgroundService = new BackgroundOperationService();
        Path initialProject = Files.createDirectory(root.resolve("initial"));
        additionalProject = Files.createDirectory(root.resolve("additional"));

        applicationService.addProject("initial", initialProject);

        applicationService.updatePort(availablePort());

        runOnFxThread(() -> {
            mainView = new MainView(
                    applicationService, backgroundService, "1.0.0", url -> fail("Unexpected external link: " + url));

            serverPanel = (ServerPanel) mainView.getTop();
            TabPane navigation = (TabPane) mainView.getCenter();
            projectsView = (ProjectsView) navigation.getTabs().getFirst().getContent();
            stage = new Stage();
            stage.setScene(new Scene(mainView, 960, 640));
            stage.show();

            return null;
        });

        awaitIdle();
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            if (stage != null) {
                runOnFxThread(() -> {
                    stage.close();
                    return null;
                });
            }
        } finally {
            try {
                if (backgroundService != null) {
                    backgroundService.shutdown();

                    assertTrue(backgroundService.awaitTermination(10, TimeUnit.SECONDS));
                }
            } finally {
                if (applicationService != null) {
                    applicationService.close();
                }
            }
        }
    }

    @Test
    void shouldLoadInitialProjects() throws Exception {
        assertSavedProject("initial", true);
        assertDisplayedProject("initial", true);

        assertEquals(ServerState.STOPPED, applicationService.getServerState());

        assertRestartRequired(false);
    }

    @Test
    void shouldValidateBlankFieldsAndCancelAddDialog() throws Exception {
        interactWithDialog("add-project-button", pane -> {
            TextField name = field(pane, "my-project");
            TextField root = field(pane, "Select or enter a directory");
            Button add = dialogButton(pane, "Add Project");

            assertTrue(add.isDisabled());

            root.setText(additionalProject.toString());

            assertTrue(add.isDisabled());

            name.setText("   ");

            assertTrue(add.isDisabled());

            name.setText("\u00A0\u00A0");

            assertTrue(add.isDisabled());

            name.setText("Valid Project");

            assertFalse(add.isDisabled());

            root.setText("   ");

            assertTrue(add.isDisabled());

            root.setText("\u00A0");

            assertTrue(add.isDisabled());

            root.setText(additionalProject.toString());

            assertFalse(add.isDisabled());

            dialogButton(pane, "Cancel").fire();
        });

        assertSavedProject("Valid Project", false);
        assertDisplayedProject("Valid Project", false);

        assertRestartRequired(false);
    }

    @Test
    void shouldRejectDuplicateProjectAndPreserveList() throws Exception {
        addProject("initial");

        assertEquals(1, applicationService.getConfiguration().projects().projects().size());

        assertDisplayedProject("initial", true);

        runOnFxThread(() -> {
            Label summary = (Label) projectsView.lookup(".projects-summary");

            assertTrue(summary.getStyleClass().contains("projects-error"));
            assertTrue(summary.getText().contains("Failed to add project"));

            assertFalse(projectButton("add-project-button").isDisabled());
            assertFalse(projectButton("refresh-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldPreserveProjectsWhenSavingFailsOnWindows() throws Exception {
        assumeTrue(File.separatorChar == '\\', "Windows file attributes required");

        startServer();
        selectProject("initial");

        Path file = tempDir.resolve("config/projects.json");
        String originalContent = Files.readString(file);

        try {
            Files.setAttribute(file, "dos:readonly", true);

            addProject("additional");
        } finally {
            Files.setAttribute(file, "dos:readonly", false);
        }

        assertEquals(originalContent, Files.readString(file));
        assertDisplayedProject("initial", true);
        assertDisplayedProject("additional", false);
        assertActiveProject("additional", false);
        assertRestartRequired(false);

        runOnFxThread(() -> {
            Label summary = (Label) projectsView.lookup(".projects-summary");

            assertTrue(summary.getText().startsWith("Failed to add project"));
            assertFalse(projectButton("add-project-button").isDisabled());
            assertFalse(projectButton("remove-project-button").isDisabled());
            assertFalse(projectButton("refresh-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldRecoverWhenProjectIsAddedButReloadFails() throws Exception {
        startServer();

        Path file = tempDir.resolve("config/settings.json");
        String originalContent = Files.readString(file);

        try {
            Files.writeString(file, "{invalid json");

            addProject("additional");

            assertReloadFailure(true);
            assertActiveProject("additional", false);

            refreshProjects();

            assertEditingDisabled();
        } finally {
            Files.writeString(file, originalContent);
        }

        assertSavedProject("additional", true);

        refreshProjects();

        assertDisplayedProject("additional", true);
        assertActiveProject("additional", false);
        assertRestartRequired(true);

        selectProject("additional");

        runOnFxThread(() -> {
            assertFalse(projectButton("add-project-button").isDisabled());
            assertFalse(projectButton("remove-project-button").isDisabled());
            assertFalse(projectButton("refresh-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldPreserveRestartNoticeUntilRemovedProjectIsReloaded() throws Exception {
        startServer();
        addProject("additional");

        assertRestartRequired(true);

        Path file = tempDir.resolve("config/settings.json");
        String originalContent = Files.readString(file);

        try {
            Files.writeString(file, "{invalid json");

            removeProject("additional");

            assertReloadFailure(true);
            assertActiveProject("initial", true);
            assertActiveProject("additional", false);
        } finally {
            Files.writeString(file, originalContent);
        }

        assertSavedProject("additional", false);

        refreshProjects();

        assertDisplayedProject("initial", true);
        assertDisplayedProject("additional", false);
        assertRestartRequired(false);
    }

    @Test
    void shouldNotRequireRestartAfterReloadFailureWhileStopped() throws Exception {
        Path file = tempDir.resolve("config/settings.json");
        String originalContent = Files.readString(file);

        try {
            Files.writeString(file, "{invalid json");

            removeProject("initial");

            assertReloadFailure(false);
            assertEquals(ServerState.STOPPED, applicationService.getServerState());
        } finally {
            Files.writeString(file, originalContent);
        }

        assertSavedProject("initial", false);

        refreshProjects();

        assertDisplayedProject("initial", false);
        assertRestartRequired(false);
    }

    @Test
    void shouldAddAndRemoveProjectsWhileServerIsStopped() throws Exception {
        addProject("Additional Project");

        assertSavedProject("Additional Project", true);
        assertDisplayedProject("Additional Project", true);

        assertRestartRequired(false);

        selectProject("Additional Project");

        interactWithDialog("remove-project-button", pane -> dialogButton(pane, "Cancel").fire());

        assertSavedProject("Additional Project", true);

        removeProject("Additional Project");

        assertSavedProject("Additional Project", false);
        assertDisplayedProject("Additional Project", false);

        assertTrue(Files.isDirectory(additionalProject));

        assertRestartRequired(false);
    }

    @Test
    void shouldApplyProjectChangesOnlyAfterRestart() throws Exception {
        startServer();

        assertActiveProject("initial", true);
        assertRestartRequired(false);

        addProject("additional");

        assertSavedProject("additional", true);
        assertDisplayedProject("additional", true);
        assertActiveProject("additional", false);

        assertRestartRequired(true);

        interactWithDialog("restart-button", pane -> dialogButton(pane, "Cancel").fire());

        assertRestartRequired(true);
        assertActiveProject("additional", false);

        restartServer();

        assertActiveProject("additional", true);
        assertRestartRequired(false);

        removeProject("additional");

        assertSavedProject("additional", false);
        assertDisplayedProject("additional", false);

        assertActiveProject("additional", true);
        assertRestartRequired(true);

        restartServer();

        assertActiveProject("additional", false);
        assertRestartRequired(false);

        assertTrue(Files.isDirectory(additionalProject));

        assertEquals(ServerState.RUNNING, applicationService.getServerState());
    }

    @Test
    void shouldClearRestartNoticeWhenChangesAreReverted() throws Exception {
        startServer();

        addProject("additional");

        assertRestartRequired(true);

        removeProject("additional");

        assertSavedProject("additional", false);
        assertActiveProject("additional", false);

        assertRestartRequired(false);

        assertEquals(ServerState.RUNNING, applicationService.getServerState());
    }

    @Test
    void shouldPreserveRestartNoticeAcrossNavigation() throws Exception {
        startServer();

        addProject("additional");

        assertRestartRequired(true);

        runOnFxThread(() -> {
            TabPane navigation = (TabPane) mainView.getCenter();

            for (var tab : navigation.getTabs()) {
                navigation.getSelectionModel().select(tab);

                assertTrue(serverPanel.lookup(".restart-notice").isVisible());

                assertTrue(serverPanel.lookup(".restart-button")
                        .getStyleClass()
                        .contains("restart-required"));
            }

            return null;
        });
    }

    @Test
    void shouldClearRestartNoticeAfterStoppingServer() throws Exception {
        startServer();

        addProject("additional");

        assertRestartRequired(true);

        runOnFxThread(() -> {
            serverButton("stop-button").fire();
            return null;
        });

        awaitIdle();

        assertEquals(ServerState.STOPPED, applicationService.getServerState());

        assertRestartRequired(false);
        assertSavedProject("additional", true);

        startServer();

        assertActiveProject("additional", true);
        assertRestartRequired(false);
    }

    private void refreshProjects() throws Exception {
        runOnFxThread(() -> {
            projectButton("refresh-button").fire();

            return null;
        });

        awaitIdle();
    }

    private void assertReloadFailure(boolean restartRequired) throws Exception {
        assertEditingDisabled();

        runOnFxThread(() -> {
            Label summary = (Label) projectsView.lookup(".projects-summary");

            assertTrue(summary.getStyleClass().contains("projects-error"));
            assertEquals(
                    "The configuration was saved, but the project list "
                            + "could not be reloaded. Use Refresh to retry.",
                    summary.getText());

            assertEquals(restartRequired, serverPanel.lookup(".restart-notice").isVisible());

            return null;
        });
    }

    private void assertEditingDisabled() throws Exception {
        runOnFxThread(() -> {
            assertTrue(table().getItems().isEmpty());
            assertNull(projectsView.getSelectedProject());
            assertTrue(projectButton("add-project-button").isDisabled());
            assertTrue(projectButton("remove-project-button").isDisabled());
            assertFalse(projectButton("refresh-button").isDisabled());

            return null;
        });
    }

    private void startServer() throws Exception {
        runOnFxThread(() -> {
            serverButton("start-button").fire();
            return null;
        });

        awaitIdle();

        assertEquals(ServerState.RUNNING, applicationService.getServerState());
    }

    private void restartServer() throws Exception {
        interactWithDialog("restart-button", pane -> dialogButton(pane, "Restart").fire());

        assertEquals(ServerState.RUNNING, applicationService.getServerState());
    }

    private void addProject(String name) throws Exception {
        interactWithDialog("add-project-button", pane -> {
            field(pane, "my-project").setText(name);

            field(pane, "Select or enter a directory").setText(additionalProject.toString());

            dialogButton(pane, "Add Project").fire();
        });
    }

    private void removeProject(String name) throws Exception {
        selectProject(name);

        interactWithDialog("remove-project-button", pane -> dialogButton(pane, "Remove").fire());
    }

    private void selectProject(String name) throws Exception {
        runOnFxThread(() -> {
            var project = table().getItems()
                    .stream()
                    .filter(entry -> entry.getKey().equals(name))
                    .findFirst()
                    .orElseThrow();

            table().getSelectionModel().select(project);

            return null;
        });
    }

    private void interactWithDialog(String buttonClass, Consumer<DialogPane> interaction) throws Exception {
        CompletableFuture<Void> result = new CompletableFuture<>();

        runOnFxThread(() -> {
            Button trigger = (Button) mainView.lookup("." + buttonClass);

            assertNotNull(trigger);
            assertFalse(trigger.isDisabled());

            Platform.runLater(() -> {
                DialogPane pane = null;

                try {
                    pane = Window.getWindows()
                            .stream()
                            .filter(Window::isShowing)
                            .filter(window -> window.getScene() != null)
                            .map(window -> window.getScene().getRoot())
                            .filter(DialogPane.class::isInstance)
                            .map(DialogPane.class::cast)
                            .findFirst()
                            .orElseThrow();

                    interaction.accept(pane);

                    result.complete(null);
                } catch (Throwable failure) {
                    result.completeExceptionally(failure);
                } finally {
                    if (pane != null
                            && pane.getScene() != null
                            && pane.getScene()
                            .getWindow()
                            .isShowing()) {
                        Button cancel = (Button) pane.lookupButton(ButtonType.CANCEL);

                        if (cancel != null) {
                            cancel.fire();
                        }
                    }
                }
            });

            trigger.fire();

            return null;
        });

        result.get(5, TimeUnit.SECONDS);

        awaitIdle();
    }

    private void awaitIdle() throws Exception {
        CompletableFuture<Void> idle = new CompletableFuture<>();

        runOnFxThread(() -> {
            if (!backgroundService.isBusy()) {
                idle.complete(null);
                return null;
            }

            backgroundService.busyProperty().addListener(new ChangeListener<>() {
                @Override
                public void changed(
                        ObservableValue<? extends Boolean> observable, Boolean oldValue, Boolean newValue) {
                    if (!newValue) {
                        observable.removeListener(this);
                        idle.complete(null);
                    }
                }
            });

            return null;
        });

        idle.get(10, TimeUnit.SECONDS);
    }

    private void assertSavedProject(String name, boolean expected) throws Exception {
        assertEquals(expected, applicationService.getConfiguration().projects().projects().containsKey(name));
    }

    private void assertActiveProject(String name, boolean expected) {
        assertEquals(
                expected,
                applicationService.getActiveConfiguration()
                        .orElseThrow()
                        .projects().projects().containsKey(name));
    }

    private void assertDisplayedProject(String name, boolean expected) throws Exception {
        runOnFxThread(() -> {
            assertEquals(
                    expected,
                    table().getItems()
                            .stream()
                            .anyMatch(entry -> entry.getKey().equals(name)));

            return null;
        });
    }

    private void assertRestartRequired(boolean expected) throws Exception {
        assertEquals(expected, applicationService.isRestartRequired());

        runOnFxThread(() -> {
            var notice = serverPanel.lookup(".restart-notice");

            assertEquals(expected, notice.isVisible());
            assertEquals(expected, notice.isManaged());

            assertEquals(
                    expected,
                    serverButton("restart-button")
                            .getStyleClass()
                            .contains("restart-required"));

            return null;
        });
    }

    private static TextField field(DialogPane pane, String prompt) {
        return pane.lookupAll(".text-field")
                .stream()
                .filter(TextField.class::isInstance)
                .map(TextField.class::cast)
                .filter(field -> prompt.equals(field.getPromptText()))
                .findFirst()
                .orElseThrow();
    }

    private static Button dialogButton(DialogPane pane, String text) {
        ButtonType type = pane.getButtonTypes()
                .stream()
                .filter(button -> text.equals(button.getText()))
                .findFirst()
                .orElseThrow();

        return (Button) pane.lookupButton(type);
    }

    @SuppressWarnings("unchecked")
    private TableView<Map.Entry<String, String>> table() {
        return (TableView<Map.Entry<String, String>>) projectsView.lookup(".projects-table");
    }

    private Button projectButton(String styleClass) {
        return (Button) projectsView.lookup("." + styleClass);
    }

    private Button serverButton(String styleClass) {
        return (Button) serverPanel.lookup("." + styleClass);
    }

    private static int availablePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            return socket.getLocalPort();
        }
    }
}
