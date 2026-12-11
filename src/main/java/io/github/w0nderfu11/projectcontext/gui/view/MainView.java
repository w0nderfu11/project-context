package io.github.w0nderfu11.projectcontext.gui.view;

import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;

public final class MainView extends BorderPane {

    public MainView() {
        setCenter(new Label("Project Context"));
    }
}