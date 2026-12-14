package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class SettingsViewTest {

    @Test
    void shouldDisplayInitialLoadingState() throws Exception {
        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            assertEquals(
                    "Loading settings...",
                    status(view).getText()
            );

            assertEquals(
                    "127.0.0.1",
                    hostField(view).getText()
            );

            assertFalse(hostField(view).isEditable());
            assertTrue(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());
            assertFalse(validation(view).isVisible());

            assertLoader(view, true);

            return null;
        });
    }

    @Test
    void shouldDisplayLoadedSettingsAndResourceLimits()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);

            assertEquals("8765", portField(view).getText());
            assertFalse(portField(view).isDisabled());
            assertTrue(portField(view).isEditable());

            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());
            assertFalse(validation(view).isVisible());

            assertEquals(
                    "Settings loaded.",
                    status(view).getText()
            );

            Set<String> limits = content(view)
                    .lookupAll(".settings-limit-value")
                    .stream()
                    .map(Label.class::cast)
                    .map(Label::getText)
                    .collect(Collectors.toSet());

            assertEquals(
                    Set.of(
                            "256 KiB",
                            "300 lines",
                            "10 files"
                    ),
                    limits
            );

            assertLoader(view, false);

            return null;
        });
    }

    @Test
    void shouldValidatePortValues() throws Exception {
        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);

            List<String> invalidValues = List.of(
                    "",
                    " ",
                    "0",
                    "-1",
                    "+1",
                    "65536",
                    "100000",
                    "8765.0",
                    "abc",
                    " 8765",
                    "8765 ",
                    "１２３４",
                    "١٢٣٤"
            );

            for (String value : invalidValues) {
                portField(view).setText(value);

                assertFalse(view.canSave(), value);
                assertTrue(saveButton(view).isDisabled(), value);
                assertTrue(validation(view).isVisible(), value);
                assertTrue(validation(view).isManaged(), value);
            }

            List<String> validValues = List.of(
                    "1",
                    "1024",
                    "9000",
                    "65535"
            );

            for (String value : validValues) {
                portField(view).setText(value);

                assertTrue(view.canSave(), value);
                assertFalse(saveButton(view).isDisabled(), value);
                assertFalse(validation(view).isVisible(), value);
                assertFalse(validation(view).isManaged(), value);
            }

            return null;
        });
    }

    @Test
    void shouldEnableSaveOnlyForChangedPort()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);

            assertFalse(view.canSave());

            portField(view).setText("9000");

            assertTrue(view.canSave());

            assertEquals(
                    "Unsaved changes.",
                    status(view).getText()
            );

            portField(view).setText("8765");

            assertFalse(view.canSave());

            assertEquals(
                    "Settings loaded.",
                    status(view).getText()
            );

            portField(view).setText("08765");

            assertFalse(view.canSave());
            assertFalse(validation(view).isVisible());

            return null;
        });
    }

    @Test
    void shouldDispatchSaveActionOnlyWhenAllowed()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            List<Integer> savedPorts = new ArrayList<>();

            view.setSaveAction(savedPorts::add);
            view.showSettings(8765);

            saveButton(view).fire();

            portField(view).setText("65536");
            saveButton(view).fire();

            assertTrue(savedPorts.isEmpty());

            portField(view).setText("9000");
            saveButton(view).fire();

            assertEquals(
                    List.of(9000),
                    savedPorts
            );

            view.setBusy(true);
            saveButton(view).fire();

            assertEquals(
                    List.of(9000),
                    savedPorts
            );

            view.setBusy(false);
            view.invalidateConfiguration();

            saveButton(view).fire();

            assertEquals(
                    List.of(9000),
                    savedPorts
            );

            return null;
        });
    }

    @Test
    void shouldDisableControlsWhileBusyOrConfigurationIsInvalid()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);
            portField(view).setText("9000");

            assertTrue(view.canSave());

            view.setBusy(true);

            assertTrue(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());

            view.setBusy(false);

            assertFalse(portField(view).isDisabled());
            assertTrue(view.canSave());

            view.invalidateConfiguration();

            assertTrue(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());

            view.showSettings(8765);

            assertFalse(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());

            return null;
        });
    }

    @Test
    void shouldDisplaySavingStateAndSavedConfiguration()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);
            portField(view).setText("9000");

            view.showSaving();
            view.setBusy(true);

            assertEquals(
                    "Saving settings...",
                    status(view).getText()
            );

            assertLoader(view, true);

            assertTrue(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());

            view.showSaved(9000);
            view.setBusy(false);

            assertEquals(
                    "Settings saved.",
                    status(view).getText()
            );

            assertEquals("9000", portField(view).getText());

            assertFalse(portField(view).isDisabled());
            assertTrue(saveButton(view).isDisabled());
            assertFalse(view.canSave());

            assertLoader(view, false);

            return null;
        });
    }

    @Test
    void shouldRecoverAfterOperationFailure()
            throws Exception {

        runOnFxThread(() -> {
            SettingsView view = new SettingsView();

            view.showSettings(8765);
            portField(view).setText("9000");

            view.showSaving();
            view.setBusy(true);

            view.showError("Failed to save settings");
            view.setBusy(false);

            assertEquals(
                    "Failed to save settings",
                    status(view).getText()
            );

            assertTrue(
                    status(view).getStyleClass()
                            .contains("settings-error")
            );

            assertEquals("9000", portField(view).getText());
            assertTrue(view.canSave());

            assertLoader(view, false);

            view.showLoading();

            assertTrue(portField(view).isDisabled());
            assertFalse(view.canSave());

            assertLoader(view, true);

            view.showError("Failed to load settings");

            assertTrue(portField(view).isDisabled());
            assertFalse(view.canSave());

            assertLoader(view, false);

            view.showSettings(8765);

            assertEquals("8765", portField(view).getText());

            assertEquals(
                    "Settings loaded.",
                    status(view).getText()
            );

            assertFalse(
                    status(view).getStyleClass()
                            .contains("settings-error")
            );

            assertFalse(portField(view).isDisabled());
            assertFalse(view.canSave());

            assertLoader(view, false);

            return null;
        });
    }

    private static Parent content(SettingsView view) {
        ScrollPane scrollPane = (ScrollPane) view.lookup(
                ".settings-scroll-pane"
        );

        return (Parent) scrollPane.getContent();
    }

    private static TextField hostField(SettingsView view) {
        return (TextField) content(view).lookup(
                ".settings-host-field"
        );
    }

    private static TextField portField(SettingsView view) {
        return (TextField) content(view).lookup(
                ".settings-port-field"
        );
    }

    private static Button saveButton(SettingsView view) {
        return (Button) content(view).lookup(
                ".settings-save-button"
        );
    }

    private static Label validation(SettingsView view) {
        return (Label) content(view).lookup(
                ".settings-validation"
        );
    }

    private static Label status(SettingsView view) {
        return (Label) view.lookup(".settings-status");
    }

    private static void assertLoader(
            SettingsView view,
            boolean expected
    ) {
        ProgressIndicator loader =
                (ProgressIndicator) view.lookup(
                        ".settings-status-loader"
                );

        assertEquals(expected, loader.isVisible());
        assertEquals(expected, loader.isManaged());

        assertTrue(loader.isIndeterminate());
    }
}