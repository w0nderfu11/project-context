package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.controller.ServerController.Operation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;
import javafx.util.Duration;

public final class ServerPanel extends VBox {

    private final Circle stateIndicator = new Circle(4);
    private final Label serverState = new Label("STOPPED");
    private final TextField endpointField = new TextField();

    private final Button copyButton = new Button("Copy URL");
    private final Button startButton = new Button("Start");
    private final Button stopButton = new Button("Stop");
    private final Button restartButton = new Button("Restart");

    private final Label restartNotice =
            new Label("Restart required");

    private Button loadingButton;
    private Node originalGraphic;

    public ServerPanel() {
        getStyleClass().add("server-panel");

        setSpacing(14);

        configureControls();
        configureRestartNotice();

        getChildren().addAll(
                createHeader(),
                createEndpointSection(),
                createActionRow()
        );
    }

    private void configureControls() {
        stateIndicator.getStyleClass().add("state-indicator");
        serverState.getStyleClass().add("server-state");

        endpointField.getStyleClass().add("endpoint-field");
        endpointField.setEditable(false);
        endpointField.setFocusTraversable(false);
        endpointField.setPromptText("Server is not running");

        copyButton.getStyleClass().add("copy-button");
        startButton.getStyleClass().add("start-button");
        stopButton.getStyleClass().add("stop-button");
        restartButton.getStyleClass().add("restart-button");

        copyButton.setGraphic(createIcon(
                "M 5 5 H 14 V 15 H 5 Z M 2 11 V 2 H 11"
        ));

        startButton.setGraphic(createIcon(
                "M 4 2 L 13 8 L 4 14 Z"
        ));

        stopButton.setGraphic(createIcon(
                "M 3 3 H 13 V 13 H 3 Z"
        ));

        restartButton.setGraphic(createIcon(
                "M 14 2 V 6 H 10 "
                        + "M 14 6 A 6 6 0 1 0 14 10"
        ));

        copyButton.setDisable(true);
        startButton.setDisable(true);
        stopButton.setDisable(true);
        restartButton.setDisable(true);
    }

    private HBox createHeader() {
        Label title = new Label("MCP Server");
        title.getStyleClass().add("section-title");

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox state = new HBox(
                6,
                stateIndicator,
                serverState
        );

        state.getStyleClass().add("state-badge");
        state.setAlignment(Pos.CENTER);

        HBox header = new HBox(
                12,
                title,
                spacer,
                restartNotice,
                state
        );

        header.setAlignment(Pos.CENTER_LEFT);

        return header;
    }

    private VBox createEndpointSection() {
        Label endpointLabel = new Label("MCP Endpoint");
        endpointLabel.getStyleClass().add("field-label");

        HBox.setHgrow(endpointField, Priority.ALWAYS);

        HBox endpointRow = new HBox(
                8,
                endpointField,
                copyButton
        );

        endpointRow.setAlignment(Pos.CENTER_LEFT);

        return new VBox(
                6,
                endpointLabel,
                endpointRow
        );
    }

    private HBox createActionRow() {
        HBox actionRow = new HBox(
                8,
                startButton,
                stopButton,
                restartButton
        );

        actionRow.setAlignment(Pos.CENTER_LEFT);

        return actionRow;
    }

    private void configureRestartNotice() {
        restartNotice.getStyleClass().add("restart-notice");

        restartNotice.setGraphic(createIcon(
                "M 8 2 L 15 14 H 1 Z "
                        + "M 8 6 V 9 M 8 11 V 11.5"
        ));

        restartNotice.setGraphicTextGap(6);

        Tooltip tooltip = new Tooltip(
                "Restart the server to apply configuration changes."
        );

        tooltip.setShowDelay(Duration.millis(300));

        restartNotice.setTooltip(tooltip);

        restartNotice.managedProperty().bind(
                restartNotice.visibleProperty()
        );

        restartNotice.setVisible(false);
    }

    private SVGPath createIcon(String content) {
        SVGPath icon = new SVGPath();

        icon.setContent(content);
        icon.getStyleClass().add("button-icon");

        return icon;
    }

    public void setActions(
            Runnable startAction,
            Runnable stopAction,
            Runnable restartAction
    ) {
        startButton.setOnAction(event -> startAction.run());
        stopButton.setOnAction(event -> stopAction.run());
        restartButton.setOnAction(event -> restartAction.run());

        copyButton.setOnAction(event -> copyEndpoint());
    }

    public void setRestartRequired(boolean required) {
        restartNotice.setVisible(required);

        restartButton.getStyleClass().remove("restart-required");

        if (required) {
            restartButton.getStyleClass().add("restart-required");
        }
    }

    public void render(
            ServerState state,
            int localPort,
            boolean busy,
            Operation operation
    ) {
        boolean running = state == ServerState.RUNNING;
        boolean stopped = state == ServerState.STOPPED;
        boolean failed = state == ServerState.FAILED;

        getStyleClass().removeAll(
                "server-running",
                "server-failed",
                "server-transition"
        );

        if (busy && operation != null) {
            getStyleClass().add("server-transition");

            serverState.setText(switch (operation) {
                case START -> "STARTING";
                case STOP -> "STOPPING";
                case RESTART -> "RESTARTING";
            });

            endpointField.setPromptText(switch (operation) {
                case START -> "Starting server...";
                case STOP -> "Stopping server...";
                case RESTART -> "Restarting server...";
            });

            endpointField.clear();

            updateLoader(switch (operation) {
                case START -> startButton;
                case STOP -> stopButton;
                case RESTART -> restartButton;
            });

        } else {
            serverState.setText(state.name());

            if (running) {
                getStyleClass().add("server-running");
            } else if (failed) {
                getStyleClass().add("server-failed");
            }

            endpointField.setPromptText("Server is not running");

            endpointField.setText(
                    running && localPort > 0
                            ? "http://127.0.0.1:" + localPort + "/mcp"
                            : ""
            );

            updateLoader(null);
        }

        startButton.setDisable(busy || !stopped);
        stopButton.setDisable(busy || !(running || failed));
        restartButton.setDisable(busy || !(running || failed));

        copyButton.setDisable(
                busy || endpointField.getText().isEmpty()
        );
    }

    private void copyEndpoint() {
        ClipboardContent content = new ClipboardContent();

        content.putString(endpointField.getText());

        Clipboard.getSystemClipboard().setContent(content);
    }

    private void updateLoader(Button button) {
        if (loadingButton == button) {
            return;
        }

        if (loadingButton != null) {
            loadingButton.setGraphic(originalGraphic);
            loadingButton.getStyleClass().remove("operation-active");

            loadingButton = null;
            originalGraphic = null;
        }

        if (button == null) {
            return;
        }

        ProgressIndicator loader = new ProgressIndicator();

        loader.setMinSize(18, 18);
        loader.setPrefSize(18, 18);
        loader.setMaxSize(18, 18);

        loader.getStyleClass().add("operation-loader");

        originalGraphic = button.getGraphic();
        loadingButton = button;

        button.setGraphic(loader);
        button.getStyleClass().add("operation-active");
    }
}