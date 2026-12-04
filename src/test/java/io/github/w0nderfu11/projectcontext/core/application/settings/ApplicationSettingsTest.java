package io.github.w0nderfu11.projectcontext.core.application.settings;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ApplicationSettingsTest {

    @Test
    void shouldCreateDefaultSettings() {
        assertEquals(
                8765,
                ApplicationSettings.defaults().port()
        );
    }

    @Test
    void shouldAcceptCustomPort() {
        ApplicationSettings settings =
                new ApplicationSettings(9000);

        assertEquals(9000, settings.port());
    }

    @Test
    void shouldAcceptMinimumPort() {
        assertEquals(
                1,
                new ApplicationSettings(1).port()
        );
    }

    @Test
    void shouldAcceptMaximumPort() {
        assertEquals(
                65535,
                new ApplicationSettings(65535).port()
        );
    }

    @Test
    void shouldRejectPortBelowMinimum() {
        for (int port : new int[]{0, -1, Integer.MIN_VALUE}) {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new ApplicationSettings(port)
            );

            assertEquals(
                    "port must be between 1 and 65535",
                    exception.getMessage()
            );
        }
    }

    @Test
    void shouldRejectPortAboveMaximum() {
        for (int port : new int[]{65536, Integer.MAX_VALUE}) {
            IllegalArgumentException exception = assertThrows(
                    IllegalArgumentException.class,
                    () -> new ApplicationSettings(port)
            );

            assertEquals(
                    "port must be between 1 and 65535",
                    exception.getMessage()
            );
        }
    }
}