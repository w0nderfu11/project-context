package io.github.w0nderfu11.projectcontext.gui.view;

import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class ProjectsViewTest {

    @Test
    void shouldDisplayRegisteredProjects() throws Exception {
        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of(
                    "beta", "/projects/beta",
                    "alpha", "/projects/alpha"
            ));

            assertEquals(
                    List.of("alpha", "beta"),
                    projectNames(view)
            );

            assertEquals(
                    "Registered projects: 2",
                    summary(view).getText()
            );

            assertEquals(
                    List.of("Project name", "Root directory"),
                    table(view).getColumns()
                            .stream()
                            .map(TableColumn::getText)
                            .toList()
            );

            return null;
        });
    }

    @Test
    void shouldDisplayEmptyProjectList() throws Exception {
        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of());

            assertTrue(table(view).getItems().isEmpty());

            assertEquals(
                    "Registered projects: 0",
                    summary(view).getText()
            );

            assertEquals(
                    "No registered projects",
                    ((Label) table(view).getPlaceholder()).getText()
            );

            assertTrue(button(view, "remove-project-button")
                    .isDisabled());

            return null;
        });
    }

    @Test
    void shouldEnableRemoveOnlyWhenProjectIsSelected()
            throws Exception {

        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            Button remove = button(
                    view,
                    "remove-project-button"
            );

            assertTrue(remove.isDisabled());

            table(view).getSelectionModel().selectFirst();

            assertFalse(remove.isDisabled());

            assertEquals(
                    "alpha",
                    view.getSelectedProject().getKey()
            );

            table(view).getSelectionModel().clearSelection();

            assertTrue(remove.isDisabled());

            return null;
        });
    }

    @Test
    void shouldDisableActionsWhileBusy() throws Exception {
        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            table(view).getSelectionModel().selectFirst();

            view.setBusy(true);

            for (String styleClass : List.of(
                    "add-project-button",
                    "remove-project-button",
                    "refresh-button"
            )) {
                assertTrue(button(view, styleClass).isDisabled());
            }

            view.setBusy(false);

            for (String styleClass : List.of(
                    "add-project-button",
                    "remove-project-button",
                    "refresh-button"
            )) {
                assertFalse(button(view, styleClass).isDisabled());
            }

            return null;
        });
    }

    @Test
    void shouldPreserveSelectionAfterRefresh()
            throws Exception {

        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            table(view).getSelectionModel().selectFirst();

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha",
                    "beta", "/projects/beta"
            ));

            assertEquals(
                    "alpha",
                    view.getSelectedProject().getKey()
            );

            view.showProjects(Map.of(
                    "beta", "/projects/beta"
            ));

            assertNull(view.getSelectedProject());

            assertTrue(button(view, "remove-project-button")
                    .isDisabled());

            return null;
        });
    }

    @Test
    void shouldDispatchConfiguredActions() throws Exception {
        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            AtomicInteger add = new AtomicInteger();
            AtomicInteger remove = new AtomicInteger();
            AtomicInteger refresh = new AtomicInteger();

            view.setActions(
                    add::incrementAndGet,
                    remove::incrementAndGet,
                    refresh::incrementAndGet
            );

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            button(view, "add-project-button").fire();
            button(view, "refresh-button").fire();

            button(view, "remove-project-button").fire();

            assertEquals(0, remove.get());

            table(view).getSelectionModel().selectFirst();

            button(view, "remove-project-button").fire();

            assertEquals(1, add.get());
            assertEquals(1, remove.get());
            assertEquals(1, refresh.get());

            return null;
        });
    }

    @Test
    void shouldDisplayLoaderOnlyForActiveOperation()
            throws Exception {

        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            Map<String, String> projects = Map.of(
                    "alpha", "/projects/alpha"
            );

            view.showProjects(projects);

            List<String> styles = List.of(
                    "refresh-button",
                    "add-project-button",
                    "remove-project-button"
            );

            List<Runnable> operations = List.of(
                    view::showLoading,
                    view::showAdding,
                    view::showRemoving
            );

            for (int i = 0; i < operations.size(); i++) {
                operations.get(i).run();

                view.setBusy(true);

                for (String style : styles) {
                    Button action = button(view, style);

                    assertEquals(
                            style.equals(styles.get(i)),
                            action.getGraphic()
                                    instanceof ProgressIndicator
                    );

                    assertTrue(action.isDisabled());
                }

                view.showProjects(projects);
                view.setBusy(false);

                for (String style : styles) {
                    Button action = button(view, style);

                    assertNotNull(action.getGraphic());

                    assertFalse(action.getGraphic()
                            instanceof ProgressIndicator);

                    assertFalse(action.getStyleClass()
                            .contains("operation-active"));
                }
            }

            return null;
        });
    }

    @Test
    void shouldPreserveProjectsAfterOperationFailure()
            throws Exception {

        runOnFxThread(() -> {
            ProjectsView view = new ProjectsView();

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            table(view).getSelectionModel().selectFirst();

            view.showRemoving();
            view.setBusy(true);

            view.showError("Failed to remove project");
            view.setBusy(false);

            assertEquals(
                    List.of("alpha"),
                    projectNames(view)
            );

            assertEquals(
                    "Failed to remove project",
                    summary(view).getText()
            );

            assertTrue(summary(view).getStyleClass()
                    .contains("projects-error"));

            assertFalse(button(view, "remove-project-button")
                    .isDisabled());

            assertFalse(button(view, "remove-project-button")
                    .getGraphic() instanceof ProgressIndicator);

            view.showProjects(Map.of(
                    "alpha", "/projects/alpha"
            ));

            assertFalse(summary(view).getStyleClass()
                    .contains("projects-error"));

            return null;
        });
    }

    @Test
    void shouldRestoreAscendingSortForBothColumns()
            throws Exception {

        ProjectsView view = runOnFxThread(() -> {
            ProjectsView projectsView = new ProjectsView();

            projectsView.showProjects(Map.of(
                    "alpha", "/projects/z",
                    "beta", "/projects/a"
            ));

            return projectsView;
        });

        for (int i = 0; i < 2; i++) {
            int columnIndex = i;

            runOnFxThread(() -> {
                TableView<Map.Entry<String, String>> table =
                        table(view);

                var column = table.getColumns().get(columnIndex);

                column.setSortType(
                        TableColumn.SortType.ASCENDING
                );

                table.getSortOrder().setAll(List.of(column));

                assertEquals(
                        columnIndex == 0
                                ? List.of("alpha", "beta")
                                : List.of("beta", "alpha"),
                        projectNames(view)
                );

                column.setSortType(
                        TableColumn.SortType.DESCENDING
                );

                assertEquals(
                        columnIndex == 0
                                ? List.of("beta", "alpha")
                                : List.of("alpha", "beta"),
                        projectNames(view)
                );

                table.getSortOrder().remove(column);

                return null;
            });

            runOnFxThread(() -> {
                var table = table(view);
                var column = table.getColumns().get(columnIndex);

                assertEquals(
                        List.of(column),
                        table.getSortOrder()
                );

                assertEquals(
                        TableColumn.SortType.ASCENDING,
                        column.getSortType()
                );

                assertEquals(
                        columnIndex == 0
                                ? List.of("alpha", "beta")
                                : List.of("beta", "alpha"),
                        projectNames(view)
                );

                return null;
            });
        }
    }

    @SuppressWarnings("unchecked")
    private static TableView<Map.Entry<String, String>> table(
            ProjectsView view
    ) {
        return (TableView<Map.Entry<String, String>>)
                view.lookup(".projects-table");
    }

    private static Button button(
            ProjectsView view,
            String styleClass
    ) {
        return (Button) view.lookup("." + styleClass);
    }

    private static Label summary(ProjectsView view) {
        return (Label) view.lookup(".projects-summary");
    }

    private static List<String> projectNames(ProjectsView view) {
        return table(view).getItems()
                .stream()
                .map(Map.Entry::getKey)
                .toList();
    }
}