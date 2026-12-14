package io.github.w0nderfu11.projectcontext.gui.view;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;

final class OperationStatusBar extends HBox {

    private static final double LOADER_SIZE = 16;

    private final Label status = new Label();

    private final ProgressIndicator loader =
            new ProgressIndicator();

    private final String errorStyleClass;

    OperationStatusBar(String stylePrefix) {
        this.errorStyleClass = stylePrefix + "-error";

        status.getStyleClass().add(stylePrefix + "-status");
        status.setWrapText(true);
        status.setMinWidth(0);

        loader.getStyleClass().add(
                stylePrefix + "-status-loader"
        );

        loader.setMinSize(LOADER_SIZE, LOADER_SIZE);
        loader.setPrefSize(LOADER_SIZE, LOADER_SIZE);
        loader.setMaxSize(LOADER_SIZE, LOADER_SIZE);

        loader.setProgress(
                ProgressIndicator.INDETERMINATE_PROGRESS
        );

        loader.managedProperty().bind(
                loader.visibleProperty()
        );

        loader.setVisible(false);

        HBox.setHgrow(status, Priority.ALWAYS);

        setSpacing(8);
        setAlignment(Pos.CENTER_LEFT);

        getChildren().addAll(loader, status);
    }

    void setStatus(
            String message,
            boolean error,
            boolean loading
    ) {
        status.getStyleClass().remove(errorStyleClass);

        if (error) {
            status.getStyleClass().add(errorStyleClass);
        }

        status.setText(message);
        loader.setVisible(loading);
    }
}