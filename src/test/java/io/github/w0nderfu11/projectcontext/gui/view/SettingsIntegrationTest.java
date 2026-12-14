package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettingsStore;
import io.github.w0nderfu11.projectcontext.core.security.PolicyScope;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class SettingsIntegrationTest {

    @TempDir
    Path tempDir;

    private ApplicationService applicationService;
    private BackgroundOperationService backgroundService;

    private Stage stage;
    private MainView mainView;
    private SettingsView settingsView;
    private ServerPanel serverPanel;

    private Path configurationDirectory;
    private Path projectRoot;

    private int initialPort;
    private int updatedPort;

    @BeforeEach
    void setUp() throws Exception {
        Path root = tempDir.toRealPath();

        configurationDirectory = root.resolve("config");

        applicationService = new ApplicationService(
                configurationDirectory
        );

        backgroundService = new BackgroundOperationService();

        projectRoot = Files.createDirectory(
                root.resolve("projects")
        );

        applicationService.addProject(
                "alpha",
                Files.createDirectory(projectRoot.resolve("alpha"))
        );

        try (
                ServerSocket first = createSocket();
                ServerSocket second = createSocket()
        ) {
            initialPort = first.getLocalPort();
            updatedPort = second.getLocalPort();
        }

        applicationService.updatePort(initialPort);

        runOnFxThread(() -> {
            mainView = new MainView(
                    applicationService,
                    backgroundService,
                    "1.0.0",
                    url -> fail("Unexpected external link: " + url)
            );

            serverPanel = (ServerPanel) mainView.getTop();

            settingsView = (SettingsView) navigation()
                    .getTabs().get(2).getContent();

            stage = new Stage();
            stage.setScene(new Scene(mainView, 960, 640));
            stage.show();

            return null;
        });

        awaitIdle();
        openSettings();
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

                    assertTrue(
                            backgroundService.awaitTermination(
                                    10,
                                    TimeUnit.SECONDS
                            )
                    );
                }
            } finally {
                if (applicationService != null) {
                    applicationService.close();
                }
            }
        }
    }

    @Test
    void shouldLoadInitialSettings() throws Exception {
        assertEquals(initialPort, savedPort());

        assertDisplayedSettings(
                initialPort,
                "Settings loaded."
        );

        assertEquals(
                ServerState.STOPPED,
                applicationService.getServerState()
        );

        assertRestartRequired(false);

        runOnFxThread(() -> {
            assertEquals(
                    "127.0.0.1",
                    hostField().getText()
            );

            assertFalse(hostField().isEditable());
            assertTrue(endpointField().getText().isEmpty());

            return null;
        });
    }

    @Test
    void shouldPersistSettingsAndStartServerOnSavedPort()
            throws Exception {

        savePort(updatedPort);

        assertEquals(updatedPort, savedPort());

        assertDisplayedSettings(
                updatedPort,
                "Settings saved."
        );

        assertRestartRequired(false);

        try (ApplicationService reopened =
                     new ApplicationService(configurationDirectory)) {

            assertEquals(
                    updatedPort,
                    reopened.getConfiguration().settings().port()
            );
        }

        reopenSettings();

        assertDisplayedSettings(
                updatedPort,
                "Settings loaded."
        );

        startServer();

        assertActivePort(updatedPort);
        assertRestartRequired(false);
    }

    @Test
    void shouldDiscardUnsavedChangesWhenTabIsReopened()
            throws Exception {

        runOnFxThread(() -> {
            portField().setText(
                    Integer.toString(updatedPort)
            );

            assertTrue(settingsView.canSave());

            assertEquals(
                    "Unsaved changes.",
                    status().getText()
            );

            return null;
        });

        assertEquals(initialPort, savedPort());

        reopenSettings();

        assertDisplayedSettings(
                initialPort,
                "Settings loaded."
        );

        assertEquals(initialPort, savedPort());
        assertRestartRequired(false);
    }

    @Test
    void shouldApplyPortChangesOnlyAfterRestart()
            throws Exception {

        startServer();

        assertActivePort(initialPort);

        savePort(updatedPort);

        assertEquals(updatedPort, savedPort());
        assertActivePort(initialPort);
        assertRestartRequired(true);

        assertDisplayedSettings(
                updatedPort,
                "Settings saved."
        );

        restartServer(false);

        assertActivePort(initialPort);
        assertEquals(updatedPort, savedPort());
        assertRestartRequired(true);

        restartServer(true);

        assertActivePort(updatedPort);
        assertEquals(updatedPort, savedPort());
        assertRestartRequired(false);

        reopenSettings();

        assertDisplayedSettings(
                updatedPort,
                "Settings loaded."
        );
    }

    @Test
    void shouldClearRestartNoticeWhenPortIsRevertedOrServerIsStopped()
            throws Exception {

        startServer();

        savePort(updatedPort);

        assertRestartRequired(true);
        assertActivePort(initialPort);

        savePort(initialPort);

        assertRestartRequired(false);
        assertEquals(initialPort, savedPort());
        assertActivePort(initialPort);

        savePort(updatedPort);

        assertRestartRequired(true);
        assertActivePort(initialPort);

        stopServer();

        assertEquals(
                ServerState.STOPPED,
                applicationService.getServerState()
        );

        assertTrue(
                applicationService.getActiveConfiguration()
                        .isEmpty()
        );

        assertEquals(updatedPort, savedPort());
        assertRestartRequired(false);

        runOnFxThread(() -> {
            assertTrue(endpointField().getText().isEmpty());
            return null;
        });

        startServer();

        assertActivePort(updatedPort);
        assertRestartRequired(false);
    }

    @Test
    void shouldDeferSettingsLoadingWhileBackgroundServiceIsBusy()
            throws Exception {

        runOnFxThread(() -> {
            navigation().getSelectionModel().selectFirst();

            serverButton("start-button").fire();

            assertTrue(backgroundService.isBusy());

            navigation().getSelectionModel().select(2);

            assertFalse(settingsView.canSave());
            assertTrue(portField().isDisabled());
            assertTrue(saveButton().isDisabled());

            assertEquals(
                    "Loading settings...",
                    status().getText()
            );

            assertLoader(true);

            return null;
        });

        awaitIdle();

        assertActivePort(initialPort);

        assertDisplayedSettings(
                initialPort,
                "Settings loaded."
        );

        assertRestartRequired(false);
    }

    @Test
    void shouldRecoverAfterConfigurationLoadingFailure()
            throws Exception {

        Path settingsFile = configurationDirectory.resolve(
                "settings.json"
        );

        String originalContent = Files.readString(settingsFile);

        try {
            Files.writeString(
                    settingsFile,
                    "{invalid json"
            );

            reopenSettings();

            assertOperationError(
                    "Failed to load settings",
                    false
            );

            runOnFxThread(() -> {
                assertTrue(portField().isDisabled());
                assertTrue(saveButton().isDisabled());

                return null;
            });
        } finally {
            Files.writeString(
                    settingsFile,
                    originalContent
            );
        }

        reopenSettings();

        assertEquals(initialPort, savedPort());

        assertDisplayedSettings(
                initialPort,
                "Settings loaded."
        );

        assertRestartRequired(false);
    }

    @Test
    void shouldAllowRetryAfterSettingsSavingFailure()
            throws Exception {

        Path settingsFile = configurationDirectory.resolve(
                "settings.json"
        );

        String originalContent = Files.readString(settingsFile);

        try {
            Files.writeString(
                    settingsFile,
                    "{invalid json"
            );

            savePort(updatedPort);

            assertOperationError(
                    "Failed to save settings",
                    true
            );

            runOnFxThread(() -> {
                assertEquals(
                        Integer.toString(updatedPort),
                        portField().getText()
                );

                assertFalse(portField().isDisabled());
                assertFalse(saveButton().isDisabled());

                return null;
            });
        } finally {
            Files.writeString(
                    settingsFile,
                    originalContent
            );
        }

        assertEquals(initialPort, savedPort());

        savePort(updatedPort);

        assertEquals(updatedPort, savedPort());

        assertDisplayedSettings(
                updatedPort,
                "Settings saved."
        );

        assertRestartRequired(false);
    }

    @Test
    void shouldRecoverWhenSettingsAreSavedButConfigurationReloadFails()
            throws Exception {

        startServer();

        Path policyFile = configurationDirectory.resolve(
                "policy.json"
        );

        String originalContent = Files.readString(policyFile);

        try {
            Files.writeString(
                    policyFile,
                    "{invalid json"
            );

            savePort(updatedPort);

            assertOperationError(
                    "The settings were saved, but the configuration "
                            + "could not be reloaded.",
                    false
            );

            ApplicationSettingsStore settingsStore =
                    new ApplicationSettingsStore(
                            configurationDirectory.resolve("settings.json")
                    );

            assertEquals(
                    updatedPort,
                    settingsStore.load().port()
            );

            assertActivePort(initialPort);

            runOnFxThread(() -> {
                assertTrue(portField().isDisabled());
                assertTrue(saveButton().isDisabled());

                assertTrue(
                        serverPanel.lookup(".restart-notice")
                                .isVisible()
                );

                return null;
            });
        } finally {
            Files.writeString(
                    policyFile,
                    originalContent
            );
        }

        reopenSettings();

        assertEquals(updatedPort, savedPort());
        assertActivePort(initialPort);
        assertRestartRequired(true);

        assertDisplayedSettings(
                updatedPort,
                "Settings loaded."
        );

        savePort(initialPort);

        assertRestartRequired(false);
    }

    @Test
    void shouldPreserveRestartNoticeForOtherConfigurationChanges()
            throws Exception {

        startServer();

        Path betaRoot = Files.createDirectory(
                projectRoot.resolve("beta")
        );

        applicationService.addProject(
                "beta",
                betaRoot
        );

        reopenSettings();

        assertRestartRequired(true);

        savePort(updatedPort);
        savePort(initialPort);

        assertRestartRequired(true);
        assertActivePort(initialPort);

        assertTrue(
                applicationService.getConfiguration()
                        .projects().projects()
                        .containsKey("beta")
        );

        applicationService.addRule(
                PolicyScope.GLOBAL,
                null,
                RuleType.FILE_NAME,
                ".env"
        );

        applicationService.removeProject("beta");

        reopenSettings();

        assertRestartRequired(true);

        savePort(updatedPort);
        savePort(initialPort);

        assertRestartRequired(true);
        assertActivePort(initialPort);

        assertTrue(
                applicationService.getConfiguration()
                        .policy().global().fileNames()
                        .contains(".env")
        );

        applicationService.removeRule(
                PolicyScope.GLOBAL,
                null,
                RuleType.FILE_NAME,
                ".env"
        );

        reopenSettings();

        assertRestartRequired(false);
        assertEquals(initialPort, savedPort());
        assertActivePort(initialPort);

        assertEquals(
                applicationService.getActiveConfiguration()
                        .orElseThrow(),
                applicationService.getConfiguration()
        );
    }

    private void openSettings() throws Exception {
        runOnFxThread(() -> {
            navigation().getSelectionModel().select(2);
            return null;
        });

        awaitIdle();
    }

    private void reopenSettings() throws Exception {
        runOnFxThread(() -> {
            navigation().getSelectionModel().selectFirst();
            navigation().getSelectionModel().select(2);
            return null;
        });

        awaitIdle();
    }

    private void savePort(int port) throws Exception {
        runOnFxThread(() -> {
            portField().setText(Integer.toString(port));

            assertTrue(settingsView.canSave());
            assertFalse(saveButton().isDisabled());

            saveButton().fire();

            assertTrue(backgroundService.isBusy());
            assertTrue(portField().isDisabled());
            assertTrue(saveButton().isDisabled());

            assertEquals(
                    "Saving settings...",
                    status().getText()
            );

            assertLoader(true);

            return null;
        });

        awaitIdle();
    }

    private void startServer() throws Exception {
        runOnFxThread(() -> {
            assertFalse(serverButton("start-button").isDisabled());
            serverButton("start-button").fire();
            return null;
        });

        awaitIdle();

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );
    }

    private void stopServer() throws Exception {
        runOnFxThread(() -> {
            assertFalse(serverButton("stop-button").isDisabled());
            serverButton("stop-button").fire();
            return null;
        });

        awaitIdle();

        assertEquals(
                ServerState.STOPPED,
                applicationService.getServerState()
        );
    }

    private void restartServer(boolean confirmed)
            throws Exception {

        CompletableFuture<Void> result =
                new CompletableFuture<>();

        runOnFxThread(() -> {
            Button trigger = serverButton("restart-button");

            assertFalse(trigger.isDisabled());

            Platform.runLater(() -> {
                DialogPane pane = null;

                try {
                    pane = Window.getWindows()
                            .stream()
                            .filter(Window::isShowing)
                            .filter(window ->
                                    window.getScene() != null
                            )
                            .map(window ->
                                    window.getScene().getRoot()
                            )
                            .filter(DialogPane.class::isInstance)
                            .map(DialogPane.class::cast)
                            .findFirst()
                            .orElseThrow();

                    dialogButton(
                            pane,
                            confirmed ? "Restart" : "Cancel"
                    ).fire();

                    result.complete(null);

                } catch (Throwable failure) {
                    result.completeExceptionally(failure);

                } finally {
                    if (pane != null
                            && pane.getScene() != null
                            && pane.getScene()
                            .getWindow()
                            .isShowing()) {

                        Button cancel = (Button) pane.lookupButton(
                                ButtonType.CANCEL
                        );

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

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );
    }

    private void awaitIdle() throws Exception {
        CompletableFuture<Void> idle =
                new CompletableFuture<>();

        runOnFxThread(() -> {
            Platform.runLater(
                    () -> completeWhenIdle(idle)
            );

            return null;
        });

        idle.get(10, TimeUnit.SECONDS);
    }

    private void completeWhenIdle(
            CompletableFuture<Void> idle
    ) {
        if (!backgroundService.isBusy()) {
            idle.complete(null);
            return;
        }

        backgroundService.busyProperty().addListener(
                new ChangeListener<>() {

                    @Override
                    public void changed(
                            ObservableValue<? extends Boolean> observable,
                            Boolean oldValue,
                            Boolean newValue
                    ) {
                        if (!newValue) {
                            observable.removeListener(this);

                            Platform.runLater(
                                    () -> completeWhenIdle(idle)
                            );
                        }
                    }
                }
        );
    }

    private int savedPort() throws Exception {
        return applicationService.getConfiguration()
                .settings().port();
    }

    private void assertActivePort(int expected)
            throws Exception {

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );

        assertEquals(
                expected,
                applicationService.getLocalPort()
        );

        assertEquals(
                expected,
                applicationService.getActiveConfiguration()
                        .orElseThrow()
                        .settings().port()
        );

        runOnFxThread(() -> {
            assertEquals(
                    "http://127.0.0.1:" + expected + "/mcp",
                    endpointField().getText()
            );

            return null;
        });
    }

    private void assertDisplayedSettings(
            int expectedPort,
            String expectedStatus
    ) throws Exception {

        runOnFxThread(() -> {
            assertEquals(
                    Integer.toString(expectedPort),
                    portField().getText()
            );

            assertEquals(
                    expectedStatus,
                    status().getText()
            );

            assertFalse(
                    status().getStyleClass()
                            .contains("settings-error")
            );

            assertFalse(portField().isDisabled());
            assertTrue(saveButton().isDisabled());
            assertFalse(settingsView.canSave());

            assertFalse(validation().isVisible());
            assertFalse(validation().isManaged());

            assertLoader(false);

            return null;
        });
    }

    private void assertOperationError(
            String expected,
            boolean canSave
    ) throws Exception {

        runOnFxThread(() -> {
            assertTrue(
                    status().getText().contains(expected),
                    status().getText()
            );

            assertTrue(
                    status().getStyleClass()
                            .contains("settings-error")
            );

            assertEquals(
                    canSave,
                    settingsView.canSave()
            );

            assertLoader(false);

            return null;
        });
    }

    private void assertRestartRequired(boolean expected)
            throws Exception {

        assertEquals(
                expected,
                applicationService.isRestartRequired()
        );

        runOnFxThread(() -> {
            var notice = serverPanel.lookup(".restart-notice");

            assertEquals(expected, notice.isVisible());
            assertEquals(expected, notice.isManaged());

            assertEquals(
                    expected,
                    serverButton("restart-button")
                            .getStyleClass()
                            .contains("restart-required")
            );

            return null;
        });
    }

    private void assertLoader(boolean expected) {
        assertEquals(expected, loader().isVisible());
        assertEquals(expected, loader().isManaged());
        assertTrue(loader().isIndeterminate());
    }

    private TabPane navigation() {
        return (TabPane) mainView.getCenter();
    }

    private Parent content() {
        ScrollPane scrollPane = (ScrollPane) settingsView.lookup(
                ".settings-scroll-pane"
        );

        return (Parent) scrollPane.getContent();
    }

    private TextField hostField() {
        return (TextField) content().lookup(
                ".settings-host-field"
        );
    }

    private TextField portField() {
        return (TextField) content().lookup(
                ".settings-port-field"
        );
    }

    private Button saveButton() {
        return (Button) content().lookup(
                ".settings-save-button"
        );
    }

    private Label validation() {
        return (Label) content().lookup(
                ".settings-validation"
        );
    }

    private Label status() {
        return (Label) settingsView.lookup(
                ".settings-status"
        );
    }

    private ProgressIndicator loader() {
        return (ProgressIndicator) settingsView.lookup(
                ".settings-status-loader"
        );
    }

    private TextField endpointField() {
        return (TextField) serverPanel.lookup(
                ".endpoint-field"
        );
    }

    private Button serverButton(String styleClass) {
        return (Button) serverPanel.lookup(
                "." + styleClass
        );
    }

    private static Button dialogButton(
            DialogPane pane,
            String text
    ) {
        ButtonType type = pane.getButtonTypes()
                .stream()
                .filter(button -> text.equals(button.getText()))
                .findFirst()
                .orElseThrow();

        return (Button) pane.lookupButton(type);
    }

    private static ServerSocket createSocket()
            throws Exception {

        return new ServerSocket(
                0,
                1,
                InetAddress.getByName("127.0.0.1")
        );
    }
}