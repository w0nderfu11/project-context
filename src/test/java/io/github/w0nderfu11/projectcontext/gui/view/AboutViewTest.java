package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import javafx.scene.Parent;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.ArrayList;
import java.util.List;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class AboutViewTest {

    @Test
    void shouldDisplayApplicationInformation() throws Exception {
        runOnFxThread(() -> {
            AboutView view = createView("2.3.4");

            Parent content = content(view);

            assertEquals(
                    "Project Context",
                    label(content, ".about-title").getText()
            );

            assertEquals(
                    "Version 2.3.4 · MIT License",
                    label(content, ".about-version").getText()
            );

            assertEquals(
                    "Local MCP server for controlled access "
                            + "to project contexts.",
                    label(content, ".about-description").getText()
            );

            assertNotNull(content.lookup(".about-logo"));

            assertInstanceOf(
                    Separator.class,
                    content.lookup(".about-separator")
            );

            return null;
        });
    }

    @Test
    void shouldDisplayAllExternalLinksInOrder()
            throws Exception {

        runOnFxThread(() -> {
            AboutView view = createView("1.0.0");

            List<Hyperlink> links = links(view);

            assertEquals(
                    List.of(
                            "GitHub repository",
                            "Documentation",
                            "Security Policy",
                            "Changelog",
                            "Report an issue"
                    ),
                    links.stream()
                            .map(Hyperlink::getText)
                            .toList()
            );

            for (Hyperlink link : links) {
                assertFalse(link.isDisabled());
                assertTrue(link.isFocusTraversable());

                SVGPath icon = assertInstanceOf(
                        SVGPath.class,
                        link.getParent().lookup(
                                ".about-external-link-icon"
                        )
                );

                assertTrue(icon.isMouseTransparent());
                assertFalse(icon.getContent().isBlank());
            }

            return null;
        });
    }

    @Test
    void shouldDispatchCorrectExternalUrls()
            throws Exception {

        runOnFxThread(() -> {
            List<String> openedUrls = new ArrayList<>();

            AboutView view = new AboutView(
                    "1.0.0",
                    openedUrls::add
            );

            assertTrue(openedUrls.isEmpty());

            for (Hyperlink link : links(view)) {
                link.fire();
            }

            assertEquals(
                    List.of(
                            "https://github.com/w0nderfu11/project-context",
                            "https://github.com/w0nderfu11/project-context/blob/master/README.md",
                            "https://github.com/w0nderfu11/project-context/blob/master/SECURITY.md",
                            "https://github.com/w0nderfu11/project-context/blob/master/CHANGELOG.md",
                            "https://github.com/w0nderfu11/project-context/issues/new"
                    ),
                    openedUrls
            );

            return null;
        });
    }

    @Test
    void shouldSupportVerticalScrolling()
            throws Exception {

        runOnFxThread(() -> {
            AboutView view = createView("1.0.0");

            ScrollPane scrollPane = scrollPane(view);

            assertTrue(scrollPane.isFitToWidth());

            assertEquals(
                    ScrollPane.ScrollBarPolicy.NEVER,
                    scrollPane.getHbarPolicy()
            );

            assertEquals(
                    ScrollPane.ScrollBarPolicy.AS_NEEDED,
                    scrollPane.getVbarPolicy()
            );

            assertEquals(
                    0.0,
                    scrollPane.getMinHeight()
            );

            return null;
        });
    }

    private static AboutView createView(String version) {
        return new AboutView(
                version,
                url -> fail("Unexpected external link: " + url)
        );
    }

    private static ScrollPane scrollPane(AboutView view) {
        return (ScrollPane) view.lookup(
                ".about-scroll-pane"
        );
    }

    private static Parent content(AboutView view) {
        return (Parent) scrollPane(view).getContent();
    }

    private static Label label(
            Parent content,
            String selector
    ) {
        return (Label) content.lookup(selector);
    }

    private static List<Hyperlink> links(AboutView view) {
        VBox container = (VBox) content(view).lookup(
                ".about-links"
        );

        return container.getChildren()
                .stream()
                .map(row -> (Hyperlink) row.lookup(".about-link"))
                .toList();
    }
}