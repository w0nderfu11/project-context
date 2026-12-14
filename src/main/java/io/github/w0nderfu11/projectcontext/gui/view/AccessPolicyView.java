package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.security.RuleType;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.Pos;
import javafx.geometry.VPos;
import javafx.scene.Group;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import javafx.scene.text.Text;
import javafx.scene.text.TextAlignment;
import javafx.util.Duration;
import org.jspecify.annotations.NonNull;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class AccessPolicyView extends VBox {

    private record ScopeOption(String projectName) {

        @Override
        public @NonNull String toString() {
            return projectName == null
                    ? "Global"
                    : "Project: " + projectName;
        }
    }

    private static final ScopeOption GLOBAL = new ScopeOption(null);

    private static final String ADD_ICON =
            "M 8 2 V 14 M 2 8 H 14";

    private static final String REMOVE_ICON =
            "M 2 4 H 14 "
                    + "M 6 4 V 2 H 10 V 4 "
                    + "M 4 4 L 5 14 H 11 L 12 4 "
                    + "M 7 7 V 11 M 9 7 V 11";

    private final ComboBox<ScopeOption> scopeBox =
            new ComboBox<>();

    private final Map<RuleType, VBox> ruleContainers =
            new EnumMap<>(RuleType.class);

    private final Label status = new Label();

    private final ProgressIndicator statusLoader =
            new ProgressIndicator();

    private final BooleanProperty busy =
            new SimpleBooleanProperty(false);

    private final BooleanProperty configurationReady =
            new SimpleBooleanProperty(false);

    private final BooleanBinding controlsDisabled =
            busy.or(configurationReady.not());

    private Consumer<RuleType> addAction = type -> {};
    private BiConsumer<RuleType, String> removeAction =
            (type, value) -> {};

    private PolicyConfiguration configuration;

    public AccessPolicyView() {
        getStyleClass().addAll(
                "page-content",
                "access-policy-view"
        );

        setSpacing(14);

        configureScopeBox();

        ScrollPane scrollPane = createRulesScrollPane();
        HBox statusRow = createStatusRow();

        getChildren().addAll(
                createHeader(),
                scrollPane,
                statusRow
        );

        VBox.setVgrow(scrollPane, Priority.ALWAYS);

        showLoading();
    }

    private void configureScopeBox() {
        scopeBox.getStyleClass().add("policy-scope");
        scopeBox.setMinWidth(120);
        scopeBox.setPrefWidth(200);
        scopeBox.setMaxWidth(240);

        scopeBox.getItems().add(GLOBAL);
        scopeBox.getSelectionModel().selectFirst();

        scopeBox.disableProperty().bind(controlsDisabled);

        scopeBox.valueProperty().addListener(
                (observable, oldValue, newValue) ->
                        renderRules()
        );
    }

    private HBox createHeader() {
        Label title = new Label("Access Policy");
        title.getStyleClass().add("page-title");

        Label description = new Label(
                "Manage filesystem exclusions. "
                        + "Global rules apply to all projects."
        );

        description.getStyleClass().add("page-description");
        description.setWrapText(true);

        VBox heading = new VBox(4, title, description);

        HBox.setHgrow(heading, Priority.ALWAYS);

        HBox header = new HBox(
                16,
                heading,
                scopeBox
        );

        header.setAlignment(Pos.CENTER_LEFT);

        return header;
    }

    private ScrollPane createRulesScrollPane() {
        VBox sections = new VBox(
                10,
                createSection(RuleType.FILE_NAME, "File names"),
                createSection(RuleType.EXTENSION, "Extensions"),
                createSection(RuleType.FILE_PATH, "File paths"),
                createSection(
                        RuleType.DIRECTORY_PATH,
                        "Directory paths"
                )
        );

        sections.getStyleClass().add("policy-sections");

        ScrollPane scrollPane = new ScrollPane(sections);

        scrollPane.getStyleClass().add("policy-scroll-pane");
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

    private HBox createStatusRow() {
        status.getStyleClass().add("policy-status");
        status.setWrapText(true);
        status.setMinWidth(0);

        statusLoader.getStyleClass().add("policy-status-loader");

        statusLoader.setMinSize(16, 16);
        statusLoader.setPrefSize(16, 16);
        statusLoader.setMaxSize(16, 16);

        statusLoader.setProgress(
                ProgressIndicator.INDETERMINATE_PROGRESS
        );

        statusLoader.managedProperty().bind(
                statusLoader.visibleProperty()
        );

        statusLoader.setVisible(false);

        HBox.setHgrow(status, Priority.ALWAYS);

        HBox row = new HBox(
                8,
                statusLoader,
                status
        );

        row.setAlignment(Pos.CENTER_LEFT);

        return row;
    }

    private VBox createSection(RuleType type, String title) {
        Label heading = new Label(title);
        heading.getStyleClass().add("policy-section-title");

        Label helpIcon = createHelpIcon(type);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button addButton = createActionButton(
                ADD_ICON,
                "Add rule",
                "policy-add-button"
        );

        addButton.setOnAction(
                event -> addAction.accept(type)
        );

        HBox header = new HBox(
                8,
                heading,
                helpIcon,
                spacer,
                addButton
        );

        header.setAlignment(Pos.CENTER_LEFT);

        VBox rules = new VBox(4);
        rules.getStyleClass().add("policy-rule-list");

        ruleContainers.put(type, rules);

        VBox section = new VBox(6, header, rules);

        section.getStyleClass().add("policy-section");

        return section;
    }

    private Label createHelpIcon(RuleType type) {
        Tooltip tooltip = switch (type) {
            case FILE_NAME -> createHelpTooltip(
                    "Exclude files by their exact name.",
                    "Examples: .env, secrets.json"
            );

            case EXTENSION -> createHelpTooltip(
                    "Exclude files by extension, including the leading dot.",
                    "Examples: .log, .key, .pem"
            );

            case FILE_PATH -> createHelpTooltip(
                    "Exclude files by their project-relative path.",
                    "Examples: config/secrets.json, src/settings.xml"
            );

            case DIRECTORY_PATH -> createHelpTooltip(
                    "Exclude directories and their contents by their project-relative path.",
                    "Examples: .git, target, src/test"
            );
        };

        Label helpIcon = new Label("?");

        helpIcon.getStyleClass().add("policy-help-icon");
        helpIcon.setAlignment(Pos.CENTER);

        helpIcon.setMinSize(16, 16);
        helpIcon.setPrefSize(16, 16);
        helpIcon.setMaxSize(16, 16);

        helpIcon.setAccessibleText(tooltip.getText());
        helpIcon.setTooltip(tooltip);

        return helpIcon;
    }

    private Tooltip createHelpTooltip(
            String description,
            String examples
    ) {
        Text descriptionText = new Text(description);
        descriptionText.getStyleClass().add("policy-help-description");
        descriptionText.setWrappingWidth(280);
        descriptionText.setTextAlignment(TextAlignment.LEFT);
        descriptionText.setTextOrigin(VPos.TOP);

        Text examplesText = new Text(examples);
        examplesText.getStyleClass().add("policy-help-examples");
        examplesText.setWrappingWidth(280);
        examplesText.setTextAlignment(TextAlignment.LEFT);
        examplesText.setTextOrigin(VPos.TOP);

        examplesText.layoutYProperty().bind(
                Bindings.createDoubleBinding(
                        () -> descriptionText.getLayoutBounds().getHeight() + 6,
                        descriptionText.layoutBoundsProperty()
                )
        );

        Group content = new Group(
                descriptionText,
                examplesText
        );

        Tooltip tooltip = new Tooltip(
                description + "\n" + examples
        );

        tooltip.getStyleClass().add("policy-help-tooltip");
        tooltip.setGraphic(content);
        tooltip.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
        tooltip.setShowDelay(Duration.millis(300));

        return tooltip;
    }

    private Button createActionButton(
            String content,
            String accessibleText,
            String styleClass
    ) {
        SVGPath icon = new SVGPath();
        icon.setContent(content);
        icon.getStyleClass().add("policy-action-icon");

        Button button = new Button();
        button.setGraphic(icon);
        button.setAccessibleText(accessibleText);

        button.getStyleClass().addAll(
                "policy-action-button",
                styleClass
        );

        button.disableProperty().bind(controlsDisabled);

        return button;
    }

    public void setActions(
            Consumer<RuleType> addAction,
            BiConsumer<RuleType, String> removeAction
    ) {
        this.addAction = addAction;
        this.removeAction = removeAction;
    }

    public boolean canEditRules() {
        return !controlsDisabled.get()
                && scopeBox.getValue() != null;
    }

    public String getSelectedProjectName() {
        ScopeOption selected = scopeBox.getValue();

        if (selected == null) {
            throw new IllegalStateException(
                    "No policy scope selected"
            );
        }

        return selected.projectName();
    }

    public void showConfiguration(
            Set<String> projectNames,
            PolicyConfiguration configuration
    ) {
        this.configuration = configuration;

        ScopeOption previousSelection = scopeBox.getValue();

        List<ScopeOption> scopes = new ArrayList<>();
        scopes.add(GLOBAL);

        projectNames.stream()
                .sorted()
                .map(ScopeOption::new)
                .forEach(scopes::add);

        scopeBox.getItems().setAll(scopes);

        scopeBox.getSelectionModel().select(
                scopes.contains(previousSelection)
                        ? previousSelection
                        : GLOBAL
        );

        renderRules();

        configurationReady.set(true);
    }

    private void renderRules() {
        ScopeOption selected = scopeBox.getValue();

        if (configuration == null || selected == null) {
            return;
        }

        PolicyRules rules = selected.projectName() == null
                ? configuration.global()
                : configuration.projects().getOrDefault(
                selected.projectName(),
                PolicyRules.empty()
        );

        renderSection(RuleType.FILE_NAME, rules.fileNames());
        renderSection(RuleType.EXTENSION, rules.extensions());
        renderSection(RuleType.FILE_PATH, rules.filePaths());
        renderSection(
                RuleType.DIRECTORY_PATH,
                rules.directoryPaths()
        );

        int total = rules.fileNames().size()
                + rules.extensions().size()
                + rules.filePaths().size()
                + rules.directoryPaths().size();

        setStatus("Exclusion rules: " + total, false, false);
    }

    private void renderSection(
            RuleType type,
            List<String> values
    ) {
        VBox container = ruleContainers.get(type);

        container.getChildren().clear();

        if (values.isEmpty()) {
            Label placeholder = new Label("No exclusions");

            placeholder.getStyleClass().add(
                    "policy-placeholder"
            );

            container.getChildren().add(placeholder);

            return;
        }

        for (String value : values) {
            container.getChildren().add(
                    createRuleRow(type, value)
            );
        }
    }

    private HBox createRuleRow(
            RuleType type,
            String value
    ) {
        Label label = new Label(value);
        label.getStyleClass().add("policy-rule-value");

        label.setWrapText(true);
        label.setMinWidth(0);
        label.setMaxWidth(Double.MAX_VALUE);

        HBox.setHgrow(label, Priority.ALWAYS);

        Button removeButton = createActionButton(
                REMOVE_ICON,
                "Remove rule: " + value,
                "policy-remove-button"
        );

        removeButton.setOnAction(
                event -> removeAction.accept(type, value)
        );

        HBox row = new HBox(
                8,
                label,
                removeButton
        );

        row.getStyleClass().add("policy-rule-row");
        row.setAlignment(Pos.CENTER_LEFT);

        return row;
    }

    public void setBusy(boolean busy) {
        this.busy.set(busy);
    }

    public void invalidateConfiguration() {
        configurationReady.set(false);
    }

    public void showLoading() {
        invalidateConfiguration();
        setStatus("Loading access policy...", false, true);
    }

    public void showAdding() {
        setStatus("Adding exclusion rule...", false, true);
    }

    public void showRemoving() {
        setStatus("Removing exclusion rule...", false, true);
    }

    public void showError(String message) {
        setStatus(message, true, false);
    }

    private void setStatus(
            String message,
            boolean error,
            boolean loading
    ) {
        status.getStyleClass().remove("policy-error");

        if (error) {
            status.getStyleClass().add("policy-error");
        }

        status.setText(message);
        statusLoader.setVisible(loading);
    }
}