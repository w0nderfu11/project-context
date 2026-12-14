package io.github.w0nderfu11.projectcontext.gui.view;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.SVGPath;

import java.util.Objects;
import java.util.function.Consumer;

public final class AboutView extends VBox {

    private static final String REPOSITORY_URL =
            "https://github.com/w0nderfu11/project-context";

    private static final String DOCUMENTATION_URL =
            REPOSITORY_URL + "/blob/master/README.md";

    private static final String SECURITY_POLICY_URL =
            REPOSITORY_URL + "/blob/master/SECURITY.md";

    private static final String CHANGELOG_URL =
            REPOSITORY_URL + "/blob/master/CHANGELOG.md";

    private static final String ISSUES_URL =
            REPOSITORY_URL + "/issues/new";

    private static final String EXTERNAL_LINK_ICON =
            "M 6 3 H 3 V 13 H 13 V 10 "
                    + "M 9 3 H 13 V 7 "
                    + "M 13 3 L 7 9";

    private final Consumer<String> openDocument;

    public AboutView(
            String applicationVersion,
            Consumer<String> openDocument
    ) {
        this.openDocument = Objects.requireNonNull(openDocument);

        getStyleClass().addAll(
                "page-content",
                "about-view"
        );

        ScrollPane scrollPane = createContent(
                applicationVersion
        );

        getChildren().add(scrollPane);

        VBox.setVgrow(
                scrollPane,
                javafx.scene.layout.Priority.ALWAYS
        );
    }

    private ScrollPane createContent(
            String applicationVersion
    ) {
        Separator separator = new Separator();
        separator.getStyleClass().add("about-separator");

        VBox content = new VBox(
                16,
                createHeader(applicationVersion),
                separator,
                createLinks()
        );

        content.getStyleClass().add("about-content");

        ScrollPane scrollPane = new ScrollPane(content);

        scrollPane.getStyleClass().add("about-scroll-pane");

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

    private VBox createHeader(
            String applicationVersion
    ) {
        Label title = new Label("Project Context");
        title.getStyleClass().add("about-title");

        Label version = new Label(
                "Version " + applicationVersion
                        + " · MIT License"
        );

        version.getStyleClass().add("about-version");

        Label description = new Label(
                "Local MCP server for controlled access "
                        + "to project contexts."
        );

        description.getStyleClass().add("about-description");
        description.setWrapText(true);
        description.setAlignment(Pos.CENTER);

        Group logo = createLogo();

        VBox header = new VBox(
                8,
                logo,
                title,
                version,
                description
        );

        header.getStyleClass().add("about-header");
        header.setAlignment(Pos.CENTER);

        VBox.setMargin(
                logo,
                new Insets(0, 0, 4, 0)
        );

        return header;
    }

    private Group createLogo() {
        SVGPath top = createLogoFace(
                "M 22 0 L 44 12 L 22 25 L 0 12 Z",
                "about-logo-top"
        );

        SVGPath left = createLogoFace(
                "M 0 15 L 20 27 L 20 50 L 0 38 Z",
                "about-logo-left"
        );

        SVGPath right = createLogoFace(
                "M 24 27 L 44 15 L 44 38 L 24 50 Z",
                "about-logo-right"
        );

        Group logo = new Group(
                top,
                left,
                right
        );

        logo.getStyleClass().add("about-logo");

        return logo;
    }

    private SVGPath createLogoFace(
            String content,
            String styleClass
    ) {
        SVGPath face = new SVGPath();

        face.setContent(content);
        face.getStyleClass().add(styleClass);

        return face;
    }

    private VBox createLinks() {
        VBox links = new VBox(
                2,
                createLink(
                        "GitHub repository",
                        REPOSITORY_URL
                ),
                createLink(
                        "Documentation",
                        DOCUMENTATION_URL
                ),
                createLink(
                        "Security Policy",
                        SECURITY_POLICY_URL
                ),
                createLink(
                        "Changelog",
                        CHANGELOG_URL
                ),
                createLink(
                        "Report an issue",
                        ISSUES_URL
                )
        );

        links.getStyleClass().add("about-links");

        return links;
    }

    private StackPane createLink(
            String title,
            String url
    ) {
        Hyperlink link = new Hyperlink(title);

        link.getStyleClass().add("about-link");
        link.setAlignment(Pos.CENTER_LEFT);
        link.setMaxWidth(Double.MAX_VALUE);

        link.setOnAction(
                event -> openDocument.accept(url)
        );

        SVGPath icon = new SVGPath();

        icon.setContent(EXTERNAL_LINK_ICON);
        icon.getStyleClass().add(
                "about-external-link-icon"
        );

        icon.setMouseTransparent(true);

        StackPane row = new StackPane(
                link,
                icon
        );

        row.getStyleClass().add("about-link-row");

        StackPane.setAlignment(
                icon,
                Pos.CENTER_RIGHT
        );

        StackPane.setMargin(
                icon,
                new Insets(0, 10, 0, 0)
        );

        return row;
    }
}