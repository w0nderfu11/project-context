package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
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
import javafx.scene.control.ComboBox;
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
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class AccessPolicyIntegrationTest {

    @TempDir
    Path tempDir;

    private ApplicationService applicationService;
    private BackgroundOperationService backgroundService;

    private Stage stage;
    private MainView mainView;
    private AccessPolicyView policyView;
    private ServerPanel serverPanel;

    private Path configurationDirectory;
    private Path projectRoot;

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

        applicationService.addProject(
                "beta",
                Files.createDirectory(projectRoot.resolve("beta"))
        );

        applicationService.updatePort(availablePort());

        runOnFxThread(() -> {
            mainView = new MainView(
                    applicationService,
                    backgroundService,
                    "1.0.0",
                    url -> fail("Unexpected external link: " + url)
            );

            serverPanel = (ServerPanel) mainView.getTop();

            policyView = (AccessPolicyView) navigation()
                    .getTabs().get(1).getContent();

            stage = new Stage();
            stage.setScene(new Scene(mainView, 960, 640));
            stage.show();

            return null;
        });

        awaitIdle();

        openAccessPolicy();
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
    void shouldLoadInitialConfiguration() throws Exception {
        assertEquals(
                PolicyConfiguration.empty(),
                savedPolicy()
        );

        assertDisplayedRules(PolicyRules.empty());

        assertScopeNames(
                List.of(
                        "Global",
                        "Project: alpha",
                        "Project: beta"
                )
        );

        assertRestartRequired(false);

        runOnFxThread(() -> {
            assertNull(policyView.getSelectedProjectName());
            assertTrue(policyView.canEditRules());

            assertEquals(
                    4,
                    rulesContent()
                            .lookupAll(".policy-placeholder")
                            .size()
            );

            assertFalse(loader().isVisible());

            return null;
        });
    }

    @Test
    void shouldAddAndRemoveAllRuleTypes() throws Exception {
        addRule("File names", ".env");
        addRule("Extensions", ".log");
        addRule("File paths", "config/secrets.json");
        addRule("Directory paths", ".git");

        PolicyRules expected = new PolicyRules(
                List.of(".env"),
                List.of(".log"),
                List.of("config/secrets.json"),
                List.of(".git")
        );

        assertEquals(expected, savedPolicy().global());
        assertDisplayedRules(expected);
        assertRestartRequired(false);

        reopenAccessPolicy();

        assertDisplayedRules(expected);

        removeRule("File names", ".env");
        removeRule("Extensions", ".log");
        removeRule("File paths", "config/secrets.json");
        removeRule("Directory paths", ".git");

        assertEquals(
                PolicyConfiguration.empty(),
                savedPolicy()
        );

        assertDisplayedRules(PolicyRules.empty());
        assertRestartRequired(false);
    }

    @Test
    void shouldValidateBlankInputAndCancelDialogs()
            throws Exception {

        interactWithDialog(
                () -> addButton("File names"),
                pane -> {
                    TextField field = valueField(pane);
                    Button add = dialogButton(pane, "Add Rule");

                    assertTrue(add.isDisabled());

                    field.setText("   ");

                    assertTrue(add.isDisabled());

                    field.setText("\u00A0\u00A0");

                    assertTrue(add.isDisabled());

                    field.setText(".env");

                    assertFalse(add.isDisabled());

                    dialogButton(pane, "Cancel").fire();
                }
        );

        assertEquals(
                PolicyConfiguration.empty(),
                savedPolicy()
        );

        assertDisplayedRules(PolicyRules.empty());

        addRule("File names", ".env");

        PolicyConfiguration beforeRemoval = savedPolicy();

        interactWithDialog(
                () -> removeButton("File names", ".env"),
                pane -> {
                    assertTrue(
                            pane.getContentText()
                                    .contains("Scope: Global")
                    );

                    assertTrue(
                            pane.getContentText()
                                    .contains("Rule type: File name")
                    );

                    assertTrue(
                            pane.getContentText()
                                    .contains("Value: .env")
                    );

                    dialogButton(pane, "Cancel").fire();
                }
        );

        assertEquals(beforeRemoval, savedPolicy());

        assertDisplayedRules(beforeRemoval.global());
        assertRestartRequired(false);
    }

    @Test
    void shouldRejectInvalidRulesAndPreserveConfiguration()
            throws Exception {

        addRule("File names", ".env");

        PolicyConfiguration expected = savedPolicy();

        addRule("File names", ".env");

        assertOperationError("Duplicate");
        assertEquals(expected, savedPolicy());

        addRule("File names", ".ENV");

        assertOperationError("Duplicate");
        assertEquals(expected, savedPolicy());

        addRule("Extensions", "log");

        assertOperationError("leading dot");
        assertEquals(expected, savedPolicy());

        addRule("Extensions", ".tar.gz");

        assertOperationError("single suffix");
        assertEquals(expected, savedPolicy());

        addRule("File paths", "../secret.txt");

        assertOperationError("'..'");
        assertEquals(expected, savedPolicy());

        addRule("Directory paths", ".");

        assertOperationError("project entry");
        assertEquals(expected, savedPolicy());

        addRule("File names", "config/secret.txt");

        assertOperationError("invalid rule name");
        assertEquals(expected, savedPolicy());

        addRule("Extensions", ".pem");

        PolicyRules recovered = new PolicyRules(
                List.of(".env"),
                List.of(".pem"),
                List.of(),
                List.of()
        );

        assertEquals(recovered, savedPolicy().global());

        assertDisplayedRules(recovered);
    }

    @Test
    void shouldIsolateGlobalAndProjectRules()
            throws Exception {

        addRule("File names", ".env");

        selectScope("Project: alpha");

        assertDisplayedRules(PolicyRules.empty());

        addRule("File names", ".env");
        addRule("Directory paths", ".pem");

        PolicyRules global = new PolicyRules(
                List.of(".env"),
                List.of(),
                List.of(),
                List.of()
        );

        PolicyRules project = new PolicyRules(
                List.of(".env"),
                List.of(),
                List.of(),
                List.of(".pem")
        );

        assertEquals(
                new PolicyConfiguration(
                        global,
                        Map.of("alpha", project)
                ),
                savedPolicy()
        );

        assertDisplayedRules(project);

        selectScope("Project: beta");

        assertDisplayedRules(PolicyRules.empty());

        selectScope("Global");

        assertDisplayedRules(global);

        selectScope("Project: alpha");

        assertDisplayedRules(project);

        removeRule("File names", ".env");
        removeRule("Directory paths", ".pem");

        assertDisplayedRules(PolicyRules.empty());

        assertEquals(
                new PolicyConfiguration(global, Map.of()),
                savedPolicy()
        );

        assertTrue(
                applicationService.getConfiguration()
                        .projects().projects()
                        .containsKey("alpha")
        );

        selectScope("Global");

        assertDisplayedRules(global);
    }

    @Test
    void shouldRefreshProjectsAndPreserveSelectedScope()
            throws Exception {

        selectScope("Project: beta");

        applicationService.addProject(
                "gamma",
                Files.createDirectory(
                        projectRoot.resolve("gamma")
                )
        );

        reopenAccessPolicy();

        assertScopeNames(
                List.of(
                        "Global",
                        "Project: alpha",
                        "Project: beta",
                        "Project: gamma"
                )
        );

        runOnFxThread(() -> {
            assertEquals(
                    "beta",
                    policyView.getSelectedProjectName()
            );

            return null;
        });

        applicationService.removeProject("beta");

        reopenAccessPolicy();

        assertScopeNames(
                List.of(
                        "Global",
                        "Project: alpha",
                        "Project: gamma"
                )
        );

        runOnFxThread(() -> {
            assertNull(policyView.getSelectedProjectName());
            assertTrue(policyView.canEditRules());

            return null;
        });

        assertDisplayedRules(PolicyRules.empty());
    }

    @Test
    void shouldClearRestartNoticeWhenRulesAreReverted()
            throws Exception {

        startServer();

        assertEquals(
                PolicyConfiguration.empty(),
                activePolicy()
        );

        addRule("File names", ".env");

        assertTrue(
                savedPolicy().global().fileNames()
                        .contains(".env")
        );

        assertEquals(
                PolicyConfiguration.empty(),
                activePolicy()
        );

        assertRestartRequired(true);

        removeRule("File names", ".env");

        assertEquals(
                PolicyConfiguration.empty(),
                savedPolicy()
        );

        assertEquals(savedPolicy(), activePolicy());

        assertRestartRequired(false);

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );
    }

    @Test
    void shouldApplyPolicyChangesOnlyAfterRestart()
            throws Exception {

        startServer();

        addRule("Extensions", ".key");

        assertRestartRequired(true);

        assertFalse(
                activePolicy().global().extensions()
                        .contains(".key")
        );

        interactWithDialog(
                () -> serverButton("restart-button"),
                pane -> dialogButton(pane, "Cancel").fire()
        );

        assertRestartRequired(true);

        reopenAccessPolicy();

        assertRestartRequired(true);

        interactWithDialog(
                () -> serverButton("restart-button"),
                pane -> dialogButton(pane, "Restart").fire()
        );

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );

        assertEquals(savedPolicy(), activePolicy());

        assertTrue(
                activePolicy().global().extensions()
                        .contains(".key")
        );

        assertRestartRequired(false);

        removeRule("Extensions", ".key");

        assertRestartRequired(true);

        assertTrue(
                activePolicy().global().extensions()
                        .contains(".key")
        );

        runOnFxThread(() -> {
            serverButton("stop-button").fire();

            return null;
        });

        awaitIdle();

        assertEquals(
                ServerState.STOPPED,
                applicationService.getServerState()
        );

        assertEquals(
                PolicyConfiguration.empty(),
                savedPolicy()
        );

        assertRestartRequired(false);

        startServer();

        assertEquals(
                PolicyConfiguration.empty(),
                activePolicy()
        );

        assertRestartRequired(false);
    }

    @Test
    void shouldDeferPolicyLoadingWhileBackgroundServiceIsBusy()
            throws Exception {

        runOnFxThread(() -> {
            navigation().getSelectionModel().selectFirst();

            serverButton("start-button").fire();

            assertTrue(backgroundService.isBusy());

            navigation().getSelectionModel().select(1);

            assertFalse(policyView.canEditRules());

            assertEquals(
                    "Loading access policy...",
                    status().getText()
            );

            assertTrue(loader().isVisible());

            return null;
        });

        awaitIdle();

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );

        assertDisplayedRules(PolicyRules.empty());

        runOnFxThread(() -> {
            assertTrue(policyView.canEditRules());
            assertFalse(loader().isVisible());

            return null;
        });

        assertRestartRequired(false);
    }

    @Test
    void shouldRecoverAfterConfigurationLoadingFailure()
            throws Exception {

        addRule("File names", ".env");

        PolicyConfiguration expected = savedPolicy();

        Path policyFile = configurationDirectory.resolve(
                "policy.json"
        );

        String originalContent = Files.readString(policyFile);

        try {
            Files.writeString(policyFile, "{invalid json");

            reopenAccessPolicy();

            runOnFxThread(() -> {
                assertTrue(
                        status().getText()
                                .contains("Failed to load access policy")
                );

                assertTrue(
                        status().getStyleClass()
                                .contains("policy-error")
                );

                assertFalse(loader().isVisible());

                assertFalse(policyView.canEditRules());
                assertTrue(scopeBox().isDisabled());

                assertTrue(
                        ruleValues("File names").contains(".env")
                );

                for (String section : List.of(
                        "File names",
                        "Extensions",
                        "File paths",
                        "Directory paths"
                )) {
                    assertTrue(addButton(section).isDisabled());
                }

                assertTrue(
                        removeButton("File names", ".env")
                                .isDisabled()
                );

                return null;
            });
        } finally {
            Files.writeString(policyFile, originalContent);
        }

        reopenAccessPolicy();

        assertEquals(expected, savedPolicy());

        assertDisplayedRules(expected.global());

        runOnFxThread(() -> {
            assertTrue(policyView.canEditRules());
            assertFalse(scopeBox().isDisabled());

            return null;
        });
    }

    private void openAccessPolicy() throws Exception {
        runOnFxThread(() -> {
            navigation().getSelectionModel().select(1);

            return null;
        });

        awaitIdle();
    }

    private void reopenAccessPolicy() throws Exception {
        runOnFxThread(() -> {
            navigation().getSelectionModel().selectFirst();
            navigation().getSelectionModel().select(1);

            return null;
        });

        awaitIdle();
    }

    private void startServer() throws Exception {
        runOnFxThread(() -> {
            serverButton("start-button").fire();

            return null;
        });

        awaitIdle();

        assertEquals(
                ServerState.RUNNING,
                applicationService.getServerState()
        );
    }

    private void addRule(
            String section,
            String value
    ) throws Exception {

        interactWithDialog(
                () -> addButton(section),
                pane -> {
                    valueField(pane).setText(value);

                    dialogButton(pane, "Add Rule").fire();
                }
        );
    }

    private void removeRule(
            String section,
            String value
    ) throws Exception {

        interactWithDialog(
                () -> removeButton(section, value),
                pane -> dialogButton(pane, "Remove").fire()
        );
    }

    private void selectScope(String scope) throws Exception {
        runOnFxThread(() -> {
            int index = scopeNames().indexOf(scope);

            assertTrue(index >= 0);
            assertFalse(scopeBox().isDisabled());

            scopeBox().getSelectionModel().select(index);

            return null;
        });
    }

    private void interactWithDialog(
            Supplier<Button> triggerSupplier,
            Consumer<DialogPane> interaction
    ) throws Exception {

        CompletableFuture<Void> result =
                new CompletableFuture<>();

        runOnFxThread(() -> {
            Button trigger = triggerSupplier.get();

            assertNotNull(trigger);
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
    }

    private void awaitIdle() throws Exception {
        CompletableFuture<Void> idle =
                new CompletableFuture<>();

        runOnFxThread(() -> {
            completeWhenIdle(idle);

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

    private PolicyConfiguration savedPolicy()
            throws Exception {

        return applicationService.getConfiguration().policy();
    }

    private PolicyConfiguration activePolicy() {
        return applicationService.getActiveConfiguration()
                .orElseThrow()
                .policy();
    }

    private void assertDisplayedRules(PolicyRules expected)
            throws Exception {

        runOnFxThread(() -> {
            assertEquals(
                    expected.fileNames(),
                    ruleValues("File names")
            );

            assertEquals(
                    expected.extensions(),
                    ruleValues("Extensions")
            );

            assertEquals(
                    expected.filePaths(),
                    ruleValues("File paths")
            );

            assertEquals(
                    expected.directoryPaths(),
                    ruleValues("Directory paths")
            );

            int total = expected.fileNames().size()
                    + expected.extensions().size()
                    + expected.filePaths().size()
                    + expected.directoryPaths().size();

            assertEquals(
                    "Exclusion rules: " + total,
                    status().getText()
            );

            assertFalse(
                    status().getStyleClass()
                            .contains("policy-error")
            );

            assertFalse(loader().isVisible());
            assertFalse(loader().isManaged());

            return null;
        });
    }

    private void assertOperationError(String expected)
            throws Exception {

        runOnFxThread(() -> {
            assertTrue(
                    status().getText()
                            .contains("Failed to add exclusion rule")
            );

            assertTrue(
                    status().getText().contains(expected),
                    status().getText()
            );

            assertTrue(
                    status().getStyleClass()
                            .contains("policy-error")
            );

            assertFalse(loader().isVisible());
            assertFalse(loader().isManaged());

            assertTrue(policyView.canEditRules());

            assertEquals(
                    List.of(".env"),
                    ruleValues("File names")
            );

            return null;
        });
    }

    private void assertScopeNames(List<String> expected)
            throws Exception {

        runOnFxThread(() -> {
            assertEquals(expected, scopeNames());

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

    private TabPane navigation() {
        return (TabPane) mainView.getCenter();
    }

    private ComboBox<?> scopeBox() {
        return (ComboBox<?>) policyView.lookup(".policy-scope");
    }

    private List<String> scopeNames() {
        return scopeBox().getItems()
                .stream()
                .map(Object::toString)
                .toList();
    }

    private Parent rulesContent() {
        ScrollPane scrollPane = (ScrollPane) policyView.lookup(
                ".policy-scroll-pane"
        );

        return (Parent) scrollPane.getContent();
    }

    private Parent section(String title) {
        return rulesContent()
                .lookupAll(".policy-section")
                .stream()
                .map(Parent.class::cast)
                .filter(section -> {
                    Label heading = (Label) section.lookup(
                            ".policy-section-title"
                    );

                    return title.equals(heading.getText());
                })
                .findFirst()
                .orElseThrow();
    }

    private List<String> ruleValues(String title) {
        return section(title)
                .lookupAll(".policy-rule-value")
                .stream()
                .map(Label.class::cast)
                .map(Label::getText)
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .toList();
    }

    private Button addButton(String title) {
        return (Button) section(title)
                .lookup(".policy-add-button");
    }

    private Button removeButton(
            String title,
            String value
    ) {
        return section(title)
                .lookupAll(".policy-remove-button")
                .stream()
                .map(Button.class::cast)
                .filter(button ->
                        ("Remove rule: " + value)
                                .equals(button.getAccessibleText())
                )
                .findFirst()
                .orElseThrow();
    }

    private Button serverButton(String styleClass) {
        return (Button) serverPanel.lookup("." + styleClass);
    }

    private Label status() {
        return (Label) policyView.lookup(".policy-status");
    }

    private ProgressIndicator loader() {
        return (ProgressIndicator) policyView.lookup(
                ".policy-status-loader"
        );
    }

    private static TextField valueField(DialogPane pane) {
        return (TextField) pane.lookup(".text-field");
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

    private static int availablePort() throws Exception {
        try (ServerSocket socket = new ServerSocket(
                0,
                1,
                InetAddress.getByName("127.0.0.1")
        )) {
            return socket.getLocalPort();
        }
    }
}