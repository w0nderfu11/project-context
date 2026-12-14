package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import io.github.w0nderfu11.projectcontext.gui.controller.ServerController.Operation;
import javafx.scene.control.Label;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class StatusBarTest {

    @Test
    void shouldRenderInitialState() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            assertEquals("Server stopped", status(statusBar));
            assertEquals("v1.0.0", version(statusBar));
            assertEquals("Read-only", accessMode(statusBar));

            assertFalse(statusBar.getStyleClass()
                    .contains("server-running"));

            return null;
        });
    }

    @Test
    void shouldRenderRunningState() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            statusBar.render(ServerState.RUNNING, null);

            assertEquals("Server running", status(statusBar));
            assertTrue(statusBar.getStyleClass()
                    .contains("server-running"));

            return null;
        });
    }

    @Test
    void shouldRenderFailedState() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            statusBar.render(ServerState.RUNNING, null);
            statusBar.render(ServerState.FAILED, null);

            assertEquals("Server failed", status(statusBar));

            assertTrue(statusBar.getStyleClass()
                    .contains("server-failed"));

            assertFalse(statusBar.getStyleClass()
                    .contains("server-running"));

            return null;
        });
    }

    @Test
    void shouldRenderActiveOperations() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            for (Operation operation : Operation.values()) {
                statusBar.render(ServerState.RUNNING, operation);

                String expected = switch (operation) {
                    case START -> "Starting server...";
                    case STOP -> "Stopping server...";
                    case RESTART -> "Restarting server...";
                };

                assertEquals(expected, status(statusBar));

                assertTrue(statusBar.getStyleClass()
                        .contains("server-transition"));

                assertFalse(statusBar.getStyleClass()
                        .contains("server-running"));
            }

            return null;
        });
    }

    @Test
    void shouldRenderBackendTransitionStates() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            statusBar.render(ServerState.STARTING, null);

            assertEquals("Starting server...", status(statusBar));
            assertTrue(statusBar.getStyleClass()
                    .contains("server-transition"));

            statusBar.render(ServerState.STOPPING, null);

            assertEquals("Stopping server...", status(statusBar));
            assertTrue(statusBar.getStyleClass()
                    .contains("server-transition"));

            return null;
        });
    }

    @Test
    void shouldClearPreviousStateStyles() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.0.0");

            statusBar.render(ServerState.RUNNING, null);
            statusBar.render(ServerState.RUNNING, Operation.STOP);
            statusBar.render(ServerState.FAILED, null);
            statusBar.render(ServerState.STOPPED, null);

            assertEquals("Server stopped", status(statusBar));

            assertFalse(statusBar.getStyleClass()
                    .contains("server-running"));

            assertFalse(statusBar.getStyleClass()
                    .contains("server-failed"));

            assertFalse(statusBar.getStyleClass()
                    .contains("server-transition"));

            return null;
        });
    }

    @Test
    void shouldPreserveVersionAndAccessMode() throws Exception {
        runOnFxThread(() -> {
            StatusBar statusBar = new StatusBar("1.2.3");

            for (ServerState state : ServerState.values()) {
                statusBar.render(state, null);

                assertEquals("v1.2.3", version(statusBar));
                assertEquals("Read-only", accessMode(statusBar));
            }

            for (Operation operation : Operation.values()) {
                statusBar.render(ServerState.RUNNING, operation);

                assertEquals("v1.2.3", version(statusBar));
                assertEquals("Read-only", accessMode(statusBar));
            }

            Label accessIndicator =
                    (Label) statusBar.lookup(".access-mode");

            assertTrue(accessIndicator.isVisible());
            assertNotNull(accessIndicator.getGraphic());
            assertNotNull(accessIndicator.getTooltip());

            return null;
        });
    }

    private static String status(StatusBar statusBar) {
        return ((Label) statusBar.lookup(".server-status"))
                .getText();
    }

    private static String version(StatusBar statusBar) {
        return ((Label) statusBar.lookup(".application-version"))
                .getText();
    }

    private static String accessMode(StatusBar statusBar) {
        return ((Label) statusBar.lookup(".access-mode"))
                .getText();
    }
}