package io.github.w0nderfu11.projectcontext.gui;

import javafx.application.Application;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;

public final class ProjectContextGuiApplication extends Application {

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        StackPane root = new StackPane(
                new Label("Project Context")
        );

        Scene scene = new Scene(root, 960, 640);

        stage.setTitle("Project Context");
        stage.setScene(scene);
        stage.show();
    }
}