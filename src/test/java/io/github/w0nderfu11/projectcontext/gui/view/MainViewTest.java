package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class MainViewTest {

    @TempDir
    Path tempDir;

    private ApplicationService applicationService;
    private BackgroundOperationService backgroundService;

    @BeforeEach
    void setUp() throws Exception {
        applicationService = new ApplicationService(
                tempDir.toRealPath().resolve("config")
        );

        backgroundService = new BackgroundOperationService();
    }

    @AfterEach
    void tearDown() throws Exception {
        try {
            if (backgroundService != null) {
                backgroundService.shutdown();

                assertTrue(backgroundService.awaitTermination(
                        5,
                        TimeUnit.SECONDS
                ));
            }
        } finally {
            if (applicationService != null) {
                applicationService.close();
            }
        }
    }

    @Test
    void shouldCreateMainLayoutWithoutStartingServer()
            throws Exception {

        runOnFxThread(() -> {
            MainView view = createMainView();

            assertInstanceOf(ServerPanel.class, view.getTop());
            assertInstanceOf(TabPane.class, view.getCenter());
            assertInstanceOf(StatusBar.class, view.getBottom());

            assertEquals(
                    ServerState.STOPPED,
                    applicationService.getServerState()
            );

            return null;
        });
    }

    @Test
    void shouldCreateNavigationTabs() throws Exception {
        runOnFxThread(() -> {
            MainView view = createMainView();
            TabPane navigation = navigation(view);

            List<String> names = navigation.getTabs()
                    .stream()
                    .map(Tab::getText)
                    .toList();

            assertEquals(
                    List.of(
                            "Projects",
                            "Access Policy",
                            "Settings",
                            "About"
                    ),
                    names
            );

            assertEquals(
                    TabPane.TabClosingPolicy.UNAVAILABLE,
                    navigation.getTabClosingPolicy()
            );

            for (Tab tab : navigation.getTabs()) {
                assertNotNull(tab.getContent());
            }

            return null;
        });
    }

    @Test
    void shouldSelectProjectsByDefault() throws Exception {
        runOnFxThread(() -> {
            MainView view = createMainView();
            TabPane navigation = navigation(view);

            assertEquals(
                    0,
                    navigation.getSelectionModel().getSelectedIndex()
            );

            assertEquals(
                    "Projects",
                    navigation.getSelectionModel()
                            .getSelectedItem()
                            .getText()
            );

            return null;
        });
    }

    @Test
    void shouldPreserveMainPanelsWhenSwitchingTabs()
            throws Exception {

        runOnFxThread(() -> {
            MainView view = createMainView();
            TabPane navigation = navigation(view);

            Node serverPanel = view.getTop();
            Node statusBar = view.getBottom();

            for (Tab tab : navigation.getTabs()) {
                navigation.getSelectionModel().select(tab);

                assertSame(
                        tab,
                        navigation.getSelectionModel().getSelectedItem()
                );

                assertSame(serverPanel, view.getTop());
                assertSame(statusBar, view.getBottom());
                assertSame(navigation, view.getCenter());

                assertTrue(serverPanel.isVisible());
                assertTrue(statusBar.isVisible());
            }

            return null;
        });
    }

    @Test
    void shouldIntegrateAboutViewWithApplicationVersionAndLinkHandler()
            throws Exception {

        runOnFxThread(() -> {
            List<String> openedUrls = new ArrayList<>();

            MainView view = new MainView(
                    applicationService,
                    backgroundService,
                    "2.3.4",
                    openedUrls::add
            );

            TabPane navigation = navigation(view);

            Tab aboutTab = navigation.getTabs().get(3);

            navigation.getSelectionModel().select(aboutTab);

            AboutView aboutView = assertInstanceOf(
                    AboutView.class,
                    aboutTab.getContent()
            );

            var scrollPane = (javafx.scene.control.ScrollPane)
                    aboutView.lookup(".about-scroll-pane");

            var content = scrollPane.getContent();

            var version = (javafx.scene.control.Label)
                    content.lookup(".about-version");

            assertEquals(
                    "Version 2.3.4 · MIT License",
                    version.getText()
            );

            Hyperlink repositoryLink = content
                    .lookupAll(".about-link")
                    .stream()
                    .map(Hyperlink.class::cast)
                    .filter(link ->
                            "GitHub repository".equals(link.getText())
                    )
                    .findFirst()
                    .orElseThrow();

            repositoryLink.fire();

            assertEquals(
                    List.of(
                            "https://github.com/w0nderfu11/project-context"
                    ),
                    openedUrls
            );

            assertEquals(
                    ServerState.STOPPED,
                    applicationService.getServerState()
            );

            return null;
        });
    }

    private MainView createMainView() {
        return new MainView(
                applicationService,
                backgroundService,
                "1.0.0",
                url -> fail("Unexpected external link: " + url)
        );
    }

    private static TabPane navigation(MainView view) {
        return (TabPane) view.getCenter();
    }
}