package io.github.w0nderfu11.projectcontext.gui;

import io.github.w0nderfu11.projectcontext.core.application.ApplicationService;
import io.github.w0nderfu11.projectcontext.core.server.ServerState;
import io.github.w0nderfu11.projectcontext.gui.service.BackgroundOperationService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

class ProjectContextGuiApplicationTest {

    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tempDir;

    @Test
    void shouldInitializeApplicationWithoutStartingServer()
            throws Exception {

        ProjectContextGuiApplication application =
                new ProjectContextGuiApplication(
                        configurationDirectory()
                );

        application.init();

        try {
            assertNull(application.getInitializationError());

            ApplicationService service =
                    application.getApplicationService();

            assertNotNull(service);
            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());
        } finally {
            application.stop();
        }
    }

    @Test
    void shouldCaptureInitializationErrorWhenPolicyIsMissing()
            throws Exception {

        Path directory = configurationDirectory();

        try (ApplicationService service =
                     new ApplicationService(directory)) {

            service.addProject("project", createProject());
        }

        Path policyFile = directory.resolve("policy.json");

        Files.delete(policyFile);

        ProjectContextGuiApplication application =
                new ProjectContextGuiApplication(directory);

        application.init();

        try {
            assertInstanceOf(
                    IOException.class,
                    application.getInitializationError()
            );

            assertNull(application.getApplicationService());
            assertFalse(Files.exists(policyFile));
        } finally {
            assertDoesNotThrow(application::stop);
        }
    }

    @Test
    void shouldStopRunningServerOnApplicationShutdown()
            throws Exception {

        ProjectContextGuiApplication application =
                new ProjectContextGuiApplication(
                        configurationDirectory()
                );

        application.init();

        ApplicationService service =
                application.getApplicationService();

        try {
            assertNull(application.getInitializationError());
            assertNotNull(service);

            service.addProject("project", createProject());

            int port = availablePort();

            service.updatePort(port);
            service.startServer();

            assertEquals(ServerState.RUNNING, service.getServerState());
            assertEquals(port, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isPresent());
        } finally {
            application.stop();
        }

        assertEquals(ServerState.STOPPED, service.getServerState());
        assertEquals(-1, service.getLocalPort());
        assertTrue(service.getActiveConfiguration().isEmpty());
    }

    @Test
    @EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
    @ExtendWith(JavaFxTestSupport.class)
    void shouldWaitForBackgroundOperationBeforeClosingServer()
            throws Exception {

        ProjectContextGuiApplication application =
                new ProjectContextGuiApplication(
                        configurationDirectory()
                );

        application.init();

        ApplicationService service =
                application.getApplicationService();

        BackgroundOperationService backgroundService =
                application.getBackgroundOperationService();

        CountDownLatch operationStarted = new CountDownLatch(1);
        CountDownLatch releaseOperation = new CountDownLatch(1);
        CountDownLatch shutdownStarted = new CountDownLatch(1);

        AtomicBoolean serverStarted = new AtomicBoolean();

        try {
            assertNull(application.getInitializationError());
            assertNotNull(service);
            assertNotNull(backgroundService);

            service.addProject("project", createProject());
            service.updatePort(availablePort());

            try (ExecutorService executor =
                         Executors.newSingleThreadExecutor()) {

                Future<Void> shutdown;

                try {
                    assertTrue(runOnFxThread(() ->
                            backgroundService.execute(
                                    () -> {
                                        operationStarted.countDown();

                                        if (!releaseOperation.await(
                                                10,
                                                TimeUnit.SECONDS
                                        )) {
                                            throw new IllegalStateException(
                                                    "Operation was not released"
                                            );
                                        }

                                        service.startServer();

                                        serverStarted.set(
                                                service.getServerState()
                                                        == ServerState.RUNNING
                                        );

                                        return null;
                                    },
                                    value -> {},
                                    exception -> {}
                            )
                    ));

                    assertTrue(operationStarted.await(
                            5,
                            TimeUnit.SECONDS
                    ));

                    shutdown = executor.submit(() -> {
                        shutdownStarted.countDown();
                        application.stop();
                        return null;
                    });

                    assertTrue(shutdownStarted.await(
                            5,
                            TimeUnit.SECONDS
                    ));

                    assertThrows(
                            TimeoutException.class,
                            () -> shutdown.get(
                                    200,
                                    TimeUnit.MILLISECONDS
                            )
                    );

                    assertFalse(serverStarted.get());

                } finally {
                    releaseOperation.countDown();
                }

                shutdown.get(15, TimeUnit.SECONDS);
            }

            assertTrue(serverStarted.get());
            assertEquals(ServerState.STOPPED, service.getServerState());
            assertEquals(-1, service.getLocalPort());
            assertTrue(service.getActiveConfiguration().isEmpty());

            assertTrue(backgroundService.awaitTermination(
                    5,
                    TimeUnit.SECONDS
            ));

            assertFalse(runOnFxThread(backgroundService::isBusy));

        } finally {
            application.stop();
        }
    }

    private Path configurationDirectory() throws IOException {
        return tempDir.toRealPath().resolve("config");
    }

    private Path createProject() throws IOException {
        return Files.createDirectory(
                tempDir.toRealPath().resolve("project")
        );
    }

    private int availablePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(
                0,
                1,
                InetAddress.getByName(HOST)
        )) {
            return socket.getLocalPort();
        }
    }
}