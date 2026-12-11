package io.github.w0nderfu11.projectcontext.gui.view;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.ListChangeListener;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.util.Map;

public final class ProjectsView extends VBox {

    private final TableView<Map.Entry<String, String>> table =
            new TableView<>();

    private final Button addButton = new Button("Add Project");
    private final Button removeButton = new Button("Remove");
    private final Button refreshButton = new Button("Refresh");

    private final Label summary = new Label();
    private final Label placeholder =
            new Label("No registered projects");

    private final ProgressIndicator loader =
            new ProgressIndicator();

    private Button loadingButton;
    private boolean busy;

    public ProjectsView() {
        getStyleClass().addAll(
                "page-content",
                "projects-view"
        );

        setSpacing(14);

        configureTable();
        configureControls();

        getChildren().addAll(
                createHeader(),
                table,
                summary
        );

        VBox.setVgrow(table, Priority.ALWAYS);
    }

    private HBox createHeader() {
        Label title = new Label("Projects");
        title.getStyleClass().add("page-title");

        Label description = new Label("Registered projects");
        description.getStyleClass().add("page-description");

        VBox heading = new VBox(4, title, description);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox actions = new HBox(
                8,
                addButton,
                removeButton,
                refreshButton
        );

        actions.setAlignment(Pos.CENTER_RIGHT);

        HBox header = new HBox(
                12,
                heading,
                spacer,
                actions
        );

        header.setAlignment(Pos.CENTER_LEFT);

        return header;
    }

    private void configureTable() {
        table.getStyleClass().add("projects-table");
        table.setPlaceholder(placeholder);

        table.setColumnResizePolicy(
                TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN
        );

        TableColumn<Map.Entry<String, String>, String> nameColumn =
                new TableColumn<>("Project name");

        nameColumn.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(
                        cell.getValue().getKey()
                )
        );

        nameColumn.setMinWidth(150);
        nameColumn.setPrefWidth(200);
        nameColumn.setReorderable(false);

        TableColumn<Map.Entry<String, String>, String> pathColumn =
                new TableColumn<>("Root directory");

        pathColumn.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(
                        cell.getValue().getValue()
                )
        );

        pathColumn.setMinWidth(250);
        pathColumn.setReorderable(false);

        table.getColumns().add(nameColumn);
        table.getColumns().add(pathColumn);
        configureSorting(nameColumn);

        table.getSelectionModel()
                .selectedItemProperty()
                .addListener(
                        (observable, oldValue, newValue) ->
                                updateControls()
                );
    }

    private void configureControls() {
        addButton.getStyleClass().add("add-project-button");
        removeButton.getStyleClass().add("remove-project-button");
        refreshButton.getStyleClass().add("refresh-button");

        addButton.setGraphic(createIcon(
                "M 8 2 V 14 M 2 8 H 14"
        ));

        removeButton.setGraphic(createIcon(
                "M 2 4 H 14 "
                        + "M 6 4 V 2 H 10 V 4 "
                        + "M 4 4 L 5 14 H 11 L 12 4 "
                        + "M 7 7 V 11 M 9 7 V 11"
        ));

        refreshButton.setGraphic(createIcon(
                "M 14 2 V 6 H 10 "
                        + "M 14 6 A 6 6 0 1 0 14 10"
        ));

        summary.getStyleClass().add("projects-summary");
        placeholder.getStyleClass().add("projects-placeholder");

        summary.setWrapText(true);

        loader.setMinSize(16, 16);
        loader.setPrefSize(16, 16);
        loader.setMaxSize(16, 16);

        loader.getStyleClass().add("projects-loader");

        updateControls();
    }

    private void configureSorting(
            TableColumn<Map.Entry<String, String>, String> defaultColumn
    ) {
        table.getSortOrder().addListener(
                (ListChangeListener<TableColumn<Map.Entry<String, String>, ?>>)
                        change -> {
                            while (change.next()) {
                                if (!change.wasRemoved()
                                        || !table.getSortOrder().isEmpty()) {
                                    continue;
                                }

                                var column = change.getRemoved().getFirst();

                                Platform.runLater(() -> {
                                    if (table.getSortOrder().isEmpty()) {
                                        column.setSortType(
                                                TableColumn.SortType.ASCENDING
                                        );

                                        table.getSortOrder().add(column);
                                    }
                                });
                            }
                        }
        );

        defaultColumn.setSortType(TableColumn.SortType.ASCENDING);
        table.getSortOrder().add(defaultColumn);
    }

    private SVGPath createIcon(String content) {
        SVGPath icon = new SVGPath();

        icon.setContent(content);
        icon.getStyleClass().add("project-action-icon");

        return icon;
    }

    public void setActions(
            Runnable addAction,
            Runnable removeAction,
            Runnable refreshAction
    ) {
        addButton.setOnAction(event -> addAction.run());
        removeButton.setOnAction(event -> removeAction.run());
        refreshButton.setOnAction(event -> refreshAction.run());
    }

    public Map.Entry<String, String> getSelectedProject() {
        return table.getSelectionModel().getSelectedItem();
    }

    public void setBusy(boolean busy) {
        this.busy = busy;

        updateControls();
    }

    private void updateControls() {
        addButton.setDisable(busy);
        refreshButton.setDisable(busy);

        removeButton.setDisable(
                busy || getSelectedProject() == null
        );
    }

    public void showLoading() {
        showOperation(refreshButton, "Loading projects...");
    }

    public void showAdding() {
        showOperation(addButton, "Adding project...");
    }

    public void showRemoving() {
        showOperation(removeButton, "Removing project...");
    }

    private void showOperation(Button button, String message) {
        summary.getStyleClass().remove("projects-error");
        summary.setText(message);

        placeholder.setText(message);

        clearLoader();

        loadingButton = button;

        button.setGraphic(loader);
        button.getStyleClass().add("operation-active");
    }

    public void showProjects(Map<String, String> projects) {
        Map.Entry<String, String> selected = getSelectedProject();

        table.getItems().setAll(projects.entrySet());
        table.sort();

        table.getSelectionModel().clearSelection();

        if (selected != null) {
            for (Map.Entry<String, String> project : table.getItems()) {
                if (project.getKey().equals(selected.getKey())) {
                    table.getSelectionModel().select(project);
                    break;
                }
            }
        }

        placeholder.setText("No registered projects");

        summary.getStyleClass().remove("projects-error");
        summary.setText(
                "Registered projects: " + projects.size()
        );

        clearLoader();
        updateControls();
    }

    public void showError(String message) {
        if (!summary.getStyleClass().contains("projects-error")) {
            summary.getStyleClass().add("projects-error");
        }

        summary.setText(message);
        placeholder.setText("No projects to display");

        clearLoader();
        updateControls();
    }

    private void clearLoader() {
        if (loadingButton == null) {
            return;
        }

        loadingButton.getStyleClass().remove("operation-active");

        if (loadingButton == addButton) {
            addButton.setGraphic(createIcon(
                    "M 8 2 V 14 M 2 8 H 14"
            ));
        } else if (loadingButton == removeButton) {
            removeButton.setGraphic(createIcon(
                    "M 2 4 H 14 "
                            + "M 6 4 V 2 H 10 V 4 "
                            + "M 4 4 L 5 14 H 11 L 12 4 "
                            + "M 7 7 V 11 M 9 7 V 11"
            ));
        } else {
            refreshButton.setGraphic(createIcon(
                    "M 14 2 V 6 H 10 "
                            + "M 14 6 A 6 6 0 1 0 14 10"
            ));
        }

        loadingButton = null;
    }
}