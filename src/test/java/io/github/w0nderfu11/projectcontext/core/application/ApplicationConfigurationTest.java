package io.github.w0nderfu11.projectcontext.core.application;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.configuration.projects.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.settings.ApplicationSettings;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ApplicationConfigurationTest {

    @Test
    void shouldCreateConfigurationSnapshot() {
        ProjectConfiguration projects = ProjectConfiguration.empty();
        PolicyConfiguration policy = PolicyConfiguration.empty();
        ApplicationSettings settings = ApplicationSettings.defaults();

        ApplicationConfiguration configuration =
                new ApplicationConfiguration(
                        projects,
                        policy,
                        settings
                );

        assertSame(projects, configuration.projects());
        assertSame(policy, configuration.policy());
        assertSame(settings, configuration.settings());
    }

    @Test
    void shouldRejectNullProjects() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ApplicationConfiguration(
                        null,
                        PolicyConfiguration.empty(),
                        ApplicationSettings.defaults()
                )
        );

        assertEquals(
                "projects must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectNullPolicy() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ApplicationConfiguration(
                        ProjectConfiguration.empty(),
                        null,
                        ApplicationSettings.defaults()
                )
        );

        assertEquals(
                "policy must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectNullSettings() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new ApplicationConfiguration(
                        ProjectConfiguration.empty(),
                        PolicyConfiguration.empty(),
                        null
                )
        );

        assertEquals(
                "settings must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldConsiderEquivalentConfigurationsEqual() {
        ApplicationConfiguration first = emptyConfiguration();
        ApplicationConfiguration second = emptyConfiguration();

        assertNotSame(first, second);
        assertEquals(first, second);
        assertEquals(first.hashCode(), second.hashCode());
    }

    @Test
    void shouldDetectDifferentProjectConfigurations() {
        ApplicationConfiguration initial = emptyConfiguration();

        ProjectConfiguration projects = new ProjectConfiguration(
                Map.of(
                        "project",
                        Path.of("project").toAbsolutePath().toString()
                )
        );

        ApplicationConfiguration updated =
                new ApplicationConfiguration(
                        projects,
                        initial.policy(),
                        initial.settings()
                );

        assertNotEquals(initial, updated);
    }

    @Test
    void shouldDetectDifferentPolicyConfigurations() {
        ApplicationConfiguration initial = emptyConfiguration();

        PolicyRules rules = new PolicyRules(
                List.of("secret.txt"),
                List.of(),
                List.of(),
                List.of()
        );

        PolicyConfiguration policy = new PolicyConfiguration(
                rules,
                Map.of()
        );

        ApplicationConfiguration updated =
                new ApplicationConfiguration(
                        initial.projects(),
                        policy,
                        initial.settings()
                );

        assertNotEquals(initial, updated);
    }

    @Test
    void shouldDetectDifferentApplicationSettings() {
        ApplicationConfiguration initial = emptyConfiguration();

        ApplicationConfiguration updated =
                new ApplicationConfiguration(
                        initial.projects(),
                        initial.policy(),
                        new ApplicationSettings(9000)
                );

        assertNotEquals(initial, updated);
    }

    private ApplicationConfiguration emptyConfiguration() {
        return new ApplicationConfiguration(
                ProjectConfiguration.empty(),
                PolicyConfiguration.empty(),
                ApplicationSettings.defaults()
        );
    }
}