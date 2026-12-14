package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.gui.controller.AccessPolicyController;
import io.github.w0nderfu11.projectcontext.gui.controller.ProjectsController;
import io.github.w0nderfu11.projectcontext.gui.controller.ServerController;
import io.github.w0nderfu11.projectcontext.gui.controller.SettingsController;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import javafx.geometry.Insets;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.layout.BorderPane;

import java.util.Objects;
import java.util.function.Consumer;

public final class MainView extends BorderPane {

    public MainView(
            ApplicationService applicationService,
            BackgroundOperationService backgroundService,
            String applicationVersion,
            Consumer<String> openDocument
    ) {
        getStyleClass().add("main-view");

        getStylesheets().add(
                Objects.requireNonNull(
                        MainView.class.getResource("/gui/main.css"),
                        "GUI stylesheet not found"
                ).toExternalForm()
        );

        ServerPanel serverPanel = new ServerPanel();
        StatusBar statusBar = new StatusBar(applicationVersion);
        ProjectsView projectsView = new ProjectsView();
        AccessPolicyView accessPolicyView = new AccessPolicyView();
        SettingsView settingsView = new SettingsView();

        AboutView aboutView = new AboutView(
                applicationVersion,
                openDocument
        );

        ServerController serverController = new ServerController(
                applicationService,
                backgroundService,
                this::getScene
        );

        ProjectsController projectsController =
                new ProjectsController(
                        projectsView,
                        applicationService,
                        backgroundService,
                        serverController::setRestartRequired
                );

        AccessPolicyController accessPolicyController =
                new AccessPolicyController(
                        accessPolicyView,
                        applicationService,
                        backgroundService,
                        serverController::setRestartRequired
                );

        SettingsController settingsController =
                new SettingsController(
                        settingsView,
                        applicationService,
                        backgroundService,
                        serverController::setRestartRequired
                );

        serverPanel.setActions(
                serverController::startServer,
                serverController::stopServer,
                serverController::restartServer
        );

        serverController.snapshotProperty().addListener(
                (observable, oldValue, newValue) ->
                        renderServerState(
                                serverPanel,
                                statusBar,
                                newValue
                        )
        );

        renderServerState(
                serverPanel,
                statusBar,
                serverController.snapshotProperty().get()
        );

        TabPane navigation = createNavigation(
                projectsView,
                accessPolicyView,
                accessPolicyController,
                settingsView,
                settingsController,
                aboutView
        );

        setPadding(new Insets(16));

        BorderPane.setMargin(
                navigation,
                new Insets(16, 0, 16, 0)
        );

        setTop(serverPanel);
        setCenter(navigation);
        setBottom(statusBar);

        projectsController.loadProjects();
    }

    private TabPane createNavigation(
            ProjectsView projectsView,
            AccessPolicyView accessPolicyView,
            AccessPolicyController accessPolicyController,
            SettingsView settingsView,
            SettingsController settingsController,
            AboutView aboutView
    ) {
        TabPane navigation = new TabPane();

        navigation.getStyleClass().add("main-navigation");

        navigation.setTabClosingPolicy(
                TabPane.TabClosingPolicy.UNAVAILABLE
        );

        Tab accessPolicyTab = new Tab(
                "Access Policy",
                accessPolicyView
        );

        accessPolicyTab.setOnSelectionChanged(
                event -> accessPolicyController.setSelected(
                        accessPolicyTab.isSelected()
                )
        );

        Tab settingsTab = new Tab(
                "Settings",
                settingsView
        );

        settingsTab.setOnSelectionChanged(
                event -> settingsController.setSelected(
                        settingsTab.isSelected()
                )
        );

        navigation.getTabs().addAll(
                new Tab("Projects", projectsView),
                accessPolicyTab,
                settingsTab,
                new Tab("About", aboutView)
        );

        navigation.getSelectionModel().selectFirst();

        return navigation;
    }

    private void renderServerState(
            ServerPanel serverPanel,
            StatusBar statusBar,
            ServerController.Snapshot snapshot
    ) {
        serverPanel.render(
                snapshot.state(),
                snapshot.localPort(),
                snapshot.busy(),
                snapshot.operation()
        );

        serverPanel.setRestartRequired(
                snapshot.restartRequired()
        );

        statusBar.render(
                snapshot.state(),
                snapshot.operation()
        );
    }
}