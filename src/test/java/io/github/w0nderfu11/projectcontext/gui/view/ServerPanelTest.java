package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import io.github.w0nderfu11.projectcontext.gui.controller.ServerController.Operation;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class ServerPanelTest {

    @Test
    void shouldRenderStoppedState() throws Exception {
        runOnFxThread(() -> {
            ServerPanel panel = new ServerPanel();

            panel.render(ServerState.STOPPED, -1, false, null);

            assertEquals("STOPPED", state(panel));
            assertTrue(endpoint(panel).isEmpty());

            assertFalse(button(panel, "start-button").isDisabled());
            assertTrue(button(panel, "stop-button").isDisabled());
            assertTrue(button(panel, "restart-button").isDisabled());
            assertTrue(button(panel, "copy-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldRenderRunningState() throws Exception {
        runOnFxThread(() -> {
            ServerPanel panel = new ServerPanel();

            panel.render(ServerState.RUNNING, 8765, false, null);

            assertEquals("RUNNING", state(panel));

            assertEquals(
                    "http://127.0.0.1:8765/mcp",
                    endpoint(panel)
            );

            assertTrue(panel.getStyleClass().contains("server-running"));

            assertTrue(button(panel, "start-button").isDisabled());
            assertFalse(button(panel, "stop-button").isDisabled());
            assertFalse(button(panel, "restart-button").isDisabled());
            assertFalse(button(panel, "copy-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldRenderFailedState() throws Exception {
        runOnFxThread(() -> {
            ServerPanel panel = new ServerPanel();

            panel.render(ServerState.FAILED, -1, false, null);

            assertEquals("FAILED", state(panel));
            assertTrue(endpoint(panel).isEmpty());

            assertTrue(panel.getStyleClass().contains("server-failed"));

            assertTrue(button(panel, "start-button").isDisabled());
            assertFalse(button(panel, "stop-button").isDisabled());
            assertFalse(button(panel, "restart-button").isDisabled());
            assertTrue(button(panel, "copy-button").isDisabled());

            return null;
        });
    }

    @Test
    void shouldDisplayLoaderDuringEachOperation() throws Exception {
        runOnFxThread(() -> {
            for (Operation operation : Operation.values()) {

                ServerPanel panel = new ServerPanel();

                String buttonClass = switch (operation) {
                    case START -> "start-button";
                    case STOP -> "stop-button";
                    case RESTART -> "restart-button";
                };

                String expectedState = switch (operation) {
                    case START -> "STARTING";
                    case STOP -> "STOPPING";
                    case RESTART -> "RESTARTING";
                };

                Button activeButton = button(panel, buttonClass);
                Node originalGraphic = activeButton.getGraphic();

                panel.render(
                        ServerState.RUNNING,
                        8765,
                        true,
                        operation
                );

                assertEquals(expectedState, state(panel));
                assertTrue(endpoint(panel).isEmpty());

                assertTrue(panel.getStyleClass()
                        .contains("server-transition"));

                for (String actionClass : new String[]{
                        "start-button",
                        "stop-button",
                        "restart-button"
                }) {
                    Button actionButton = button(panel, actionClass);

                    assertTrue(actionButton.isDisabled());

                    assertEquals(
                            actionButton == activeButton,
                            actionButton.getGraphic()
                                    instanceof ProgressIndicator
                    );
                }

                assertTrue(button(panel, "copy-button").isDisabled());

                panel.render(
                        ServerState.RUNNING,
                        8765,
                        false,
                        null
                );

                assertSame(originalGraphic, activeButton.getGraphic());

                assertFalse(panel.getStyleClass()
                        .contains("server-transition"));

                assertEquals("RUNNING", state(panel));
            }

            return null;
        });
    }

    @Test
    void shouldToggleRestartNotice() throws Exception {
        runOnFxThread(() -> {
            ServerPanel panel = new ServerPanel();

            panel.render(
                    ServerState.RUNNING,
                    8765,
                    false,
                    null
            );

            Label notice = (Label) panel.lookup(".restart-notice");

            Button restart = button(panel, "restart-button");

            assertNotNull(notice);
            assertFalse(notice.isVisible());
            assertFalse(notice.isManaged());

            assertFalse(restart.getStyleClass()
                    .contains("restart-required"));

            panel.setRestartRequired(true);

            assertTrue(notice.isVisible());
            assertTrue(notice.isManaged());

            assertEquals(
                    "Restart required",
                    notice.getText()
            );

            assertNotNull(notice.getGraphic());
            assertNotNull(notice.getTooltip());

            assertEquals(
                    "Restart the server to apply configuration changes.",
                    notice.getTooltip().getText()
            );

            assertEquals(
                    300.0,
                    notice.getTooltip().getShowDelay().toMillis()
            );

            assertTrue(restart.getStyleClass()
                    .contains("restart-required"));

            panel.setRestartRequired(false);

            assertFalse(notice.isVisible());
            assertFalse(notice.isManaged());

            assertFalse(restart.getStyleClass()
                    .contains("restart-required"));

            return null;
        });
    }

    private static Button button(
            ServerPanel panel,
            String styleClass
    ) {
        return (Button) panel.lookup("." + styleClass);
    }

    private static String state(ServerPanel panel) {
        return ((Label) panel.lookup(".server-state")).getText();
    }

    private static String endpoint(ServerPanel panel) {
        return ((TextField) panel.lookup(".endpoint-field")).getText();
    }
}