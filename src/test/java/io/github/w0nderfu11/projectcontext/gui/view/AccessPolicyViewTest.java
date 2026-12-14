package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import javafx.scene.Group;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class AccessPolicyViewTest {

    @Test
    void shouldDisplayInitialLoadingState() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            assertEquals(
                    "Loading access policy...",
                    status(view).getText()
            );

            assertLoader(view, true);

            assertTrue(scopeBox(view).isDisabled());
            assertFalse(view.canEditRules());

            assertEquals(
                    4,
                    sections(view).size()
            );

            assertActionsDisabled(view, true);

            return null;
        });
    }

    @Test
    void shouldDisplayEmptyConfiguration() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.showConfiguration(
                    Set.of(),
                    PolicyConfiguration.empty()
            );

            assertEquals(
                    "Exclusion rules: 0",
                    status(view).getText()
            );

            assertEquals(
                    List.of("Global"),
                    scopeNames(view)
            );

            assertNull(view.getSelectedProjectName());
            assertTrue(view.canEditRules());

            assertEquals(
                    4,
                    rulesContent(view)
                            .lookupAll(".policy-placeholder")
                            .size()
            );

            assertTrue(
                    rulesContent(view)
                            .lookupAll(".policy-remove-button")
                            .isEmpty()
            );

            assertActionsDisabled(view, false);
            assertLoader(view, false);

            return null;
        });
    }

    @Test
    void shouldDisplayAllRuleTypes() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.showConfiguration(
                    Set.of("alpha"),
                    configuration()
            );

            assertEquals(
                    List.of(".env", "secrets.json"),
                    ruleValues(view, "File names")
            );

            assertEquals(
                    List.of(".log"),
                    ruleValues(view, "Extensions")
            );

            assertEquals(
                    List.of("config/secrets.json"),
                    ruleValues(view, "File paths")
            );

            assertEquals(
                    List.of(".git"),
                    ruleValues(view, "Directory paths")
            );

            assertEquals(
                    "Exclusion rules: 5",
                    status(view).getText()
            );

            assertEquals(
                    5,
                    rulesContent(view)
                            .lookupAll(".policy-remove-button")
                            .size()
            );

            return null;
        });
    }

    @Test
    void shouldDisplayRulesForSelectedScope() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.showConfiguration(
                    Set.of("beta", "alpha"),
                    configuration()
            );

            assertEquals(
                    List.of(
                            "Global",
                            "Project: alpha",
                            "Project: beta"
                    ),
                    scopeNames(view)
            );

            selectScope(view, "Project: alpha");

            assertEquals(
                    "alpha",
                    view.getSelectedProjectName()
            );

            assertEquals(
                    List.of("private.json"),
                    ruleValues(view, "File names")
            );

            assertTrue(
                    ruleValues(view, "Extensions").isEmpty()
            );

            assertEquals(
                    "Exclusion rules: 1",
                    status(view).getText()
            );

            selectScope(view, "Project: beta");

            assertEquals(
                    "Exclusion rules: 0",
                    status(view).getText()
            );

            selectScope(view, "Global");

            assertNull(view.getSelectedProjectName());

            assertEquals(
                    "Exclusion rules: 5",
                    status(view).getText()
            );

            assertLoader(view, false);

            return null;
        });
    }

    @Test
    void shouldPreserveScopeAndFallbackToGlobal()
            throws Exception {

        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.showConfiguration(
                    Set.of("alpha", "beta"),
                    configuration()
            );

            selectScope(view, "Project: beta");

            view.showConfiguration(
                    Set.of("alpha", "beta", "gamma"),
                    configuration()
            );

            assertEquals(
                    "beta",
                    view.getSelectedProjectName()
            );

            view.showConfiguration(
                    Set.of("alpha", "gamma"),
                    configuration()
            );

            assertNull(view.getSelectedProjectName());

            assertEquals(
                    "Global",
                    scopeBox(view).getValue().toString()
            );

            return null;
        });
    }

    @Test
    void shouldDisableActionsWhileBusyOrConfigurationIsInvalid()
            throws Exception {

        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.showConfiguration(
                    Set.of("alpha"),
                    configuration()
            );

            assertTrue(view.canEditRules());

            view.setBusy(true);

            assertTrue(scopeBox(view).isDisabled());
            assertFalse(view.canEditRules());
            assertActionsDisabled(view, true);

            for (Node icon : rulesContent(view)
                    .lookupAll(".policy-help-icon")) {

                assertFalse(icon.isDisabled());
            }

            view.setBusy(false);

            assertTrue(view.canEditRules());
            assertActionsDisabled(view, false);

            view.invalidateConfiguration();

            assertTrue(scopeBox(view).isDisabled());
            assertFalse(view.canEditRules());
            assertActionsDisabled(view, true);

            view.showConfiguration(
                    Set.of("alpha"),
                    configuration()
            );

            assertFalse(scopeBox(view).isDisabled());
            assertTrue(view.canEditRules());
            assertActionsDisabled(view, false);

            return null;
        });
    }

    @Test
    void shouldDispatchAddAndRemoveActions() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            List<RuleType> added = new ArrayList<>();
            List<Map.Entry<RuleType, String>> removed =
                    new ArrayList<>();

            view.setActions(
                    added::add,
                    (type, value) ->
                            removed.add(Map.entry(type, value))
            );

            view.showConfiguration(
                    Set.of("alpha"),
                    configuration()
            );

            addButton(view, "File names").fire();
            addButton(view, "Extensions").fire();
            addButton(view, "File paths").fire();
            addButton(view, "Directory paths").fire();

            assertEquals(
                    List.of(
                            RuleType.FILE_NAME,
                            RuleType.EXTENSION,
                            RuleType.FILE_PATH,
                            RuleType.DIRECTORY_PATH
                    ),
                    added
            );

            Button remove = (Button) section(view, "File names")
                    .lookupAll(".policy-remove-button")
                    .stream()
                    .filter(node ->
                            "Remove rule: .env".equals(
                                    node.getAccessibleText()
                            )
                    )
                    .findFirst()
                    .orElseThrow();

            remove.fire();

            assertEquals(
                    List.of(Map.entry(
                            RuleType.FILE_NAME,
                            ".env"
                    )),
                    removed
            );

            view.setBusy(true);

            addButton(view, "Extensions").fire();
            remove.fire();

            assertEquals(4, added.size());
            assertEquals(1, removed.size());

            return null;
        });
    }

    @Test
    void shouldDisplayLoaderAndRecoverAfterOperationFailure()
            throws Exception {

        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            List<Runnable> operations = List.of(
                    view::showLoading,
                    view::showAdding,
                    view::showRemoving
            );

            List<String> messages = List.of(
                    "Loading access policy...",
                    "Adding exclusion rule...",
                    "Removing exclusion rule..."
            );

            for (int index = 0; index < operations.size(); index++) {
                view.showConfiguration(
                        Set.of("alpha"),
                        configuration()
                );

                operations.get(index).run();
                view.setBusy(true);

                assertEquals(
                        messages.get(index),
                        status(view).getText()
                );

                assertLoader(view, true);
                assertActionsDisabled(view, true);

                view.showError("Operation failed");
                view.setBusy(false);

                assertLoader(view, false);

                assertEquals(
                        "Operation failed",
                        status(view).getText()
                );

                assertTrue(
                        status(view).getStyleClass()
                                .contains("policy-error")
                );

                assertEquals(
                        List.of(".env", "secrets.json"),
                        ruleValues(view, "File names")
                );

                view.showConfiguration(
                        Set.of("alpha"),
                        configuration()
                );

                assertLoader(view, false);

                assertFalse(
                        status(view).getStyleClass()
                                .contains("policy-error")
                );

                assertEquals(
                        "Exclusion rules: 5",
                        status(view).getText()
                );

                assertActionsDisabled(view, false);
            }

            return null;
        });
    }

    @Test
    void shouldDisplayCompactHelpTooltips() throws Exception {
        runOnFxThread(() -> {
            AccessPolicyView view = new AccessPolicyView();

            view.getStylesheets().add(
                    Objects.requireNonNull(
                            MainView.class.getResource("/gui/main.css")
                    ).toExternalForm()
            );

            view.showConfiguration(
                    Set.of("alpha"),
                    configuration()
            );

            Stage stage = new Stage();
            stage.setScene(new Scene(view, 960, 640));
            stage.show();

            try {
                Map<String, String> examples = Map.of(
                        "File names",
                        "Examples: .env, secrets.json",
                        "Extensions",
                        "Examples: .log, .key, .pem",
                        "File paths",
                        "Examples: config/secrets.json, src/settings.xml",
                        "Directory paths",
                        "Examples: .git, target, src/test"
                );

                for (var entry : examples.entrySet()) {
                    Label icon = (Label) section(
                            view,
                            entry.getKey()
                    ).lookup(".policy-help-icon");

                    Tooltip tooltip = icon.getTooltip();

                    assertNotNull(tooltip);

                    assertEquals(
                            Duration.millis(300),
                            tooltip.getShowDelay()
                    );

                    assertTrue(
                            tooltip.getText().contains(
                                    entry.getValue()
                            )
                    );

                    Group content = assertInstanceOf(
                            Group.class,
                            tooltip.getGraphic()
                    );

                    Text description = assertInstanceOf(
                            Text.class,
                            content.getChildren().getFirst()
                    );

                    Text example = assertInstanceOf(
                            Text.class,
                            content.getChildren().getLast()
                    );

                    assertEquals(
                            TextAlignment.LEFT,
                            description.getTextAlignment()
                    );

                    assertEquals(
                            TextAlignment.LEFT,
                            example.getTextAlignment()
                    );

                    assertEquals(
                            entry.getValue(),
                            example.getText()
                    );

                    tooltip.show(
                            icon,
                            stage.getX() + 100,
                            stage.getY() + 100
                    );

                    try {
                        tooltip.getScene().getRoot().applyCss();
                        tooltip.getScene().getRoot().layout();

                        assertTrue(tooltip.isShowing());

                        assertTrue(
                                tooltip.getWidth() > 0
                                        && tooltip.getWidth() < 400
                        );

                        assertTrue(
                                tooltip.getHeight() > 0
                                        && tooltip.getHeight() < 160
                        );

                        assertEquals(
                                description.getLayoutBounds()
                                        .getHeight() + 6,
                                example.getLayoutY(),
                                0.1
                        );
                    } finally {
                        tooltip.hide();
                    }
                }
            } finally {
                stage.close();
            }

            return null;
        });
    }

    private static PolicyConfiguration configuration() {
        return new PolicyConfiguration(
                new PolicyRules(
                        List.of("secrets.json", ".env"),
                        List.of(".log"),
                        List.of("config/secrets.json"),
                        List.of(".git")
                ),
                Map.of(
                        "alpha",
                        new PolicyRules(
                                List.of("private.json"),
                                List.of(),
                                List.of(),
                                List.of()
                        )
                )
        );
    }

    private static Parent rulesContent(AccessPolicyView view) {
        ScrollPane scrollPane = (ScrollPane) view.lookup(
                ".policy-scroll-pane"
        );

        return (Parent) scrollPane.getContent();
    }

    private static Set<Node> sections(AccessPolicyView view) {
        return rulesContent(view).lookupAll(".policy-section");
    }

    private static Parent section(
            AccessPolicyView view,
            String title
    ) {
        return sections(view)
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

    private static List<String> ruleValues(
            AccessPolicyView view,
            String title
    ) {
        return section(view, title)
                .lookupAll(".policy-rule-value")
                .stream()
                .map(Label.class::cast)
                .map(Label::getText)
                .toList();
    }

    private static ComboBox<?> scopeBox(AccessPolicyView view) {
        return (ComboBox<?>) view.lookup(".policy-scope");
    }

    private static List<String> scopeNames(AccessPolicyView view) {
        return scopeBox(view).getItems()
                .stream()
                .map(Object::toString)
                .toList();
    }

    private static void selectScope(
            AccessPolicyView view,
            String name
    ) {
        int index = scopeNames(view).indexOf(name);

        assertTrue(index >= 0);

        scopeBox(view).getSelectionModel().select(index);
    }

    private static Button addButton(
            AccessPolicyView view,
            String title
    ) {
        return (Button) section(view, title)
                .lookup(".policy-add-button");
    }

    private static Label status(AccessPolicyView view) {
        return (Label) view.lookup(".policy-status");
    }

    private static void assertLoader(
            AccessPolicyView view,
            boolean expected
    ) {
        ProgressIndicator loader =
                (ProgressIndicator) view.lookup(
                        ".policy-status-loader"
                );

        assertEquals(expected, loader.isVisible());
        assertEquals(expected, loader.isManaged());

        assertTrue(loader.isIndeterminate());
    }

    private static void assertActionsDisabled(
            AccessPolicyView view,
            boolean expected
    ) {
        for (Node action : rulesContent(view)
                .lookupAll(".policy-action-button")) {

            assertEquals(expected, action.isDisabled());
        }
    }
}