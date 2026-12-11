package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.controller.ServerController.Operation;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.shape.Circle;
import javafx.scene.shape.SVGPath;

public final class StatusBar extends HBox {

    private final Circle serverIndicator = new Circle(4);
    private final Label serverStatus = new Label();

    public StatusBar(String applicationVersion) {
        getStyleClass().add("status-bar");

        setAlignment(Pos.CENTER_LEFT);
        setSpacing(12);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Label version = new Label("v" + applicationVersion);
        version.getStyleClass().add("application-version");

        Separator separator = new Separator(
                Orientation.VERTICAL
        );

        getChildren().addAll(
                createServerStatus(),
                spacer,
                createAccessIndicator(),
                separator,
                version
        );

        render(ServerState.STOPPED, null);
    }

    private HBox createServerStatus() {
        serverIndicator.getStyleClass().add("server-indicator");
        serverStatus.getStyleClass().add("server-status");

        HBox status = new HBox(
                8,
                serverIndicator,
                serverStatus
        );

        status.setAlignment(Pos.CENTER_LEFT);

        return status;
    }

    private Label createAccessIndicator() {
        SVGPath shield = new SVGPath();

        shield.setContent(
                "M 8 1 L 14 4 V 9 "
                        + "C 14 12 11 15 8 17 "
                        + "C 5 15 2 12 2 9 V 4 Z "
                        + "M 5 9 L 7 11 L 11 7"
        );

        shield.getStyleClass().add("access-mode-icon");

        Label accessMode = new Label("Read-only", shield);

        accessMode.getStyleClass().add("access-mode");

        accessMode.setTooltip(new Tooltip(
                "MCP clients have read-only access to registered projects."
        ));

        return accessMode;
    }

    public void render(
            ServerState state,
            Operation operation
    ) {
        getStyleClass().removeAll(
                "server-running",
                "server-failed",
                "server-transition"
        );

        if (operation != null) {
            getStyleClass().add("server-transition");

            serverStatus.setText(switch (operation) {
                case START -> "Starting server...";
                case STOP -> "Stopping server...";
                case RESTART -> "Restarting server...";
            });

            return;
        }

        switch (state) {
            case STOPPED -> serverStatus.setText("Server stopped");

            case RUNNING -> {
                getStyleClass().add("server-running");
                serverStatus.setText("Server running");
            }

            case FAILED -> {
                getStyleClass().add("server-failed");
                serverStatus.setText("Server failed");
            }

            case STARTING -> {
                getStyleClass().add("server-transition");
                serverStatus.setText("Starting server...");
            }

            case STOPPING -> {
                getStyleClass().add("server-transition");
                serverStatus.setText("Stopping server...");
            }
        }
    }
}