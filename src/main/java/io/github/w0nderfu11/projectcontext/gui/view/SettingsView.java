package io.github.w0nderfu11.projectcontext.gui.view;

import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.function.IntConsumer;

public final class SettingsView extends VBox {

    private static final double LABEL_WIDTH = 180;
    private static final double FIELD_WIDTH = 300;
    private static final double FIELD_GAP = 16;

    private final TextField hostField =
            new TextField("127.0.0.1");

    private final TextField portField = new TextField();

    private final Button saveButton =
            new Button("Save settings");

    private final Label portValidation =
            new Label("Port must be between 1 and 65535.");

    private final OperationStatusBar operationStatusBar =
            new OperationStatusBar("settings");

    private final BooleanProperty busy =
            new SimpleBooleanProperty(false);

    private final BooleanProperty configurationReady =
            new SimpleBooleanProperty(false);

    private final IntegerProperty savedPort =
            new SimpleIntegerProperty();

    private final BooleanBinding controlsDisabled =
            busy.or(configurationReady.not());

    private final BooleanBinding invalidPort =
            Bindings.createBooleanBinding(
                    () -> parsePort() == 0,
                    portField.textProperty()
            );

    private final BooleanBinding saveDisabled =
            Bindings.createBooleanBinding(
                    () -> controlsDisabled.get()
                            || invalidPort.get()
                            || parsePort() == savedPort.get(),
                    controlsDisabled,
                    invalidPort,
                    portField.textProperty(),
                    savedPort
            );

    private IntConsumer saveAction = port -> {};

    public SettingsView() {
        getStyleClass().addAll(
                "page-content",
                "settings-view"
        );

        setSpacing(14);

        configureControls();

        ScrollPane scrollPane = createContent();

        getChildren().addAll(
                createHeader(),
                scrollPane,
                operationStatusBar
        );

        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        showLoading();
    }

    private void configureControls() {
        hostField.getStyleClass().addAll(
                "settings-field",
                "settings-host-field"
        );

        hostField.setEditable(false);
        hostField.setFocusTraversable(false);

        portField.getStyleClass().addAll(
                "settings-field",
                "settings-port-field"
        );

        portField.setPromptText("8765");
        portField.disableProperty().bind(controlsDisabled);

        portValidation.getStyleClass().add(
                "settings-validation"
        );

        portValidation.setWrapText(true);

        portValidation.visibleProperty().bind(
                configurationReady.and(invalidPort)
        );

        portValidation.managedProperty().bind(
                portValidation.visibleProperty()
        );

        saveButton.getStyleClass().add(
                "settings-save-button"
        );

        saveButton.disableProperty().bind(saveDisabled);

        saveButton.setOnAction(event -> {
            if (canSave()) {
                saveAction.accept(parsePort());
            }
        });

        portField.textProperty().addListener(
                (observable, oldValue, newValue) -> {
                    if (configurationReady.get()
                            && !busy.get()) {

                        operationStatusBar.setStatus(
                                parsePort() == savedPort.get()
                                        ? "Settings loaded."
                                        : "Unsaved changes.",
                                false,
                                false
                        );
                    }
                }
        );
    }

    private VBox createHeader() {
        Label title = new Label("Application settings");
        title.getStyleClass().add("page-title");

        Label description = new Label("Server configuration");
        description.getStyleClass().add("page-description");

        return new VBox(4, title, description);
    }

    private ScrollPane createContent() {
        Separator separator = new Separator();
        separator.getStyleClass().add("settings-separator");

        VBox content = new VBox(
                20,
                createServerSection(),
                separator,
                createResourceLimits()
        );

        ScrollPane scrollPane = new ScrollPane(content);

        scrollPane.getStyleClass().add(
                "settings-scroll-pane"
        );

        scrollPane.setFitToWidth(true);
        scrollPane.setMinHeight(0);

        scrollPane.setHbarPolicy(
                ScrollPane.ScrollBarPolicy.NEVER
        );

        scrollPane.setVbarPolicy(
                ScrollPane.ScrollBarPolicy.AS_NEEDED
        );

        return scrollPane;
    }

    private VBox createServerSection() {
        HBox hostRow = createFieldRow(
                "Host (read-only)",
                hostField
        );

        VBox portInput = new VBox(
                6,
                portField,
                portValidation
        );

        HBox portRow = createFieldRow(
                "Port",
                portInput
        );

        HBox actions = new HBox(saveButton);
        actions.setAlignment(Pos.CENTER_RIGHT);

        return new VBox(
                12,
                hostRow,
                portRow,
                actions
        );
    }

    private HBox createFieldRow(
            String title,
            Region field
    ) {
        Label label = new Label(title);
        label.getStyleClass().add("settings-field-label");

        configureLabelWidth(label);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        field.setMinWidth(160);
        field.setPrefWidth(FIELD_WIDTH);
        field.setMaxWidth(FIELD_WIDTH);

        HBox row = new HBox(
                FIELD_GAP,
                label,
                spacer,
                field
        );

        row.setAlignment(Pos.CENTER_LEFT);

        return row;
    }

    private VBox createResourceLimits() {
        Label title = new Label("Resource limits");
        title.getStyleClass().add(
                "settings-section-title"
        );

        return new VBox(
                12,
                title,
                createLimitRow(
                        "Maximum file size",
                        "256 KiB"
                ),
                createLimitRow(
                        "Maximum line range",
                        "300 lines"
                ),
                createLimitRow(
                        "Maximum batch size",
                        "10 files"
                )
        );
    }

    private HBox createLimitRow(
            String name,
            String value
    ) {
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add(
                "settings-limit-name"
        );

        configureLabelWidth(nameLabel);

        Label valueLabel = new Label(value);
        valueLabel.getStyleClass().add(
                "settings-limit-value"
        );

        valueLabel.setMinWidth(160);
        valueLabel.setPrefWidth(FIELD_WIDTH);
        valueLabel.setMaxWidth(FIELD_WIDTH);
        valueLabel.setAlignment(Pos.CENTER_LEFT);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox row = new HBox(
                FIELD_GAP,
                nameLabel,
                spacer,
                valueLabel
        );

        row.setAlignment(Pos.CENTER_LEFT);

        return row;
    }

    private static void configureLabelWidth(Label label) {
        label.setMinWidth(LABEL_WIDTH);
        label.setPrefWidth(LABEL_WIDTH);
        label.setMaxWidth(LABEL_WIDTH);
    }

    private int parsePort() {
        String value = portField.getText();

        if (value == null || !value.matches("[0-9]{1,5}")) {
            return 0;
        }

        int port = Integer.parseInt(value);

        return port >= 1 && port <= 65535
                ? port
                : 0;
    }

    public void setSaveAction(IntConsumer saveAction) {
        this.saveAction = saveAction;
    }

    public boolean canSave() {
        return !saveDisabled.get();
    }

    public void setBusy(boolean busy) {
        this.busy.set(busy);
    }

    public void invalidateConfiguration() {
        configurationReady.set(false);
    }

    public void showSettings(int port) {
        updateSettings(port);

        operationStatusBar.setStatus(
                "Settings loaded.",
                false,
                false
        );
    }

    public void showSaved(int port) {
        updateSettings(port);

        operationStatusBar.setStatus(
                "Settings saved.",
                false,
                false
        );
    }

    private void updateSettings(int port) {
        configurationReady.set(false);

        savedPort.set(port);
        portField.setText(Integer.toString(port));

        configurationReady.set(true);
    }

    public void showLoading() {
        invalidateConfiguration();

        operationStatusBar.setStatus(
                "Loading settings...",
                false,
                true
        );
    }

    public void showSaving() {
        operationStatusBar.setStatus(
                "Saving settings...",
                false,
                true
        );
    }

    public void showError(String message) {
        operationStatusBar.setStatus(
                message,
                true,
                false
        );
    }
}