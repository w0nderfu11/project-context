package io.github.w0nderfu11.projectcontext.gui.service;

import io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport;
import javafx.application.Platform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.github.w0nderfu11.projectcontext.gui.JavaFxTestSupport.runOnFxThread;
import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "javafx.tests", matches = "true")
@ExtendWith(JavaFxTestSupport.class)
class BackgroundOperationServiceTest {

    private final BackgroundOperationService service =
            new BackgroundOperationService();

    @AfterEach
    void shutdownService() throws InterruptedException {
        service.shutdown();
        assertTrue(service.awaitTermination(10, TimeUnit.SECONDS));
    }

    @Test
    void shouldBeIdleAfterInitialization() throws Exception {
        runOnFxThread(() -> {
            assertFalse(service.isBusy());
            assertFalse(service.busyProperty().get());
            return null;
        });
    }

    @Test
    void shouldExecuteOperationAndDeliverResult()
            throws Exception {

        AtomicBoolean operationOnFxThread = new AtomicBoolean();
        AtomicBoolean callbackOnFxThread = new AtomicBoolean();

        CompletableFuture<String> result =
                new CompletableFuture<>();

        assertTrue(runOnFxThread(() -> service.execute(
                () -> {
                    operationOnFxThread.set(
                            Platform.isFxApplicationThread()
                    );
                    return "completed";
                },
                value -> {
                    callbackOnFxThread.set(
                            Platform.isFxApplicationThread()
                    );
                    result.complete(value);
                },
                result::completeExceptionally
        )));

        assertEquals(
                "completed",
                result.get(5, TimeUnit.SECONDS)
        );

        assertFalse(operationOnFxThread.get());
        assertTrue(callbackOnFxThread.get());
        assertFalse(runOnFxThread(service::isBusy));
    }

    @Test
    void shouldDeliverOperationFailureAndReleaseBusyState()
            throws Exception {

        IOException failure =
                new IOException("Operation failed");

        AtomicBoolean callbackOnFxThread = new AtomicBoolean();

        CompletableFuture<Throwable> result =
                new CompletableFuture<>();

        assertTrue(runOnFxThread(() -> service.execute(
                () -> {
                    throw failure;
                },
                value -> result.completeExceptionally(
                        new AssertionError("Unexpected successful operation")
                ),
                exception -> {
                    callbackOnFxThread.set(
                            Platform.isFxApplicationThread()
                    );
                    result.complete(exception);
                }
        )));

        assertSame(failure, result.get(5, TimeUnit.SECONDS));
        assertTrue(callbackOnFxThread.get());
        assertFalse(runOnFxThread(service::isBusy));
    }

    @Test
    void shouldRejectOperationWhileBusy() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        AtomicBoolean secondOperationExecuted =
                new AtomicBoolean();

        CompletableFuture<String> result =
                new CompletableFuture<>();

        try {
            assertTrue(runOnFxThread(() -> service.execute(
                    () -> {
                        started.countDown();

                        if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException(
                                    "Operation was not released"
                            );
                        }

                        return "completed";
                    },
                    result::complete,
                    result::completeExceptionally
            )));

            assertTrue(started.await(5, TimeUnit.SECONDS));

            runOnFxThread(() -> {
                assertTrue(service.isBusy());
                assertTrue(service.busyProperty().get());

                assertFalse(service.execute(
                        () -> {
                            secondOperationExecuted.set(true);
                            return null;
                        },
                        value -> {},
                        exception -> {}
                ));

                return null;
            });

        } finally {
            release.countDown();
        }

        assertEquals(
                "completed",
                result.get(5, TimeUnit.SECONDS)
        );

        assertFalse(runOnFxThread(service::isBusy));

        service.shutdown();
        assertTrue(service.awaitTermination(5, TimeUnit.SECONDS));

        assertFalse(secondOperationExecuted.get());
    }

    @Test
    void shouldRejectOperationAfterShutdown() throws Exception {
        service.shutdown();

        assertFalse(runOnFxThread(() -> service.execute(
                () -> "completed",
                value -> {},
                exception -> {}
        )));

        assertFalse(runOnFxThread(service::isBusy));
        assertTrue(service.awaitTermination(5, TimeUnit.SECONDS));
    }

    @Test
    void shouldRejectSubmissionOutsideFxThread() {
        assertThrows(
                IllegalStateException.class,
                () -> service.execute(
                        () -> "completed",
                        value -> {},
                        exception -> {}
                )
        );
    }

    @Test
    void shouldFinishRunningOperationDuringShutdown()
            throws Exception {

        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);

        AtomicBoolean operationCompleted = new AtomicBoolean();
        AtomicBoolean callbackInvoked = new AtomicBoolean();

        try {
            assertTrue(runOnFxThread(() -> service.execute(
                    () -> {
                        started.countDown();

                        if (!release.await(10, TimeUnit.SECONDS)) {
                            throw new IllegalStateException(
                                    "Operation was not released"
                            );
                        }

                        operationCompleted.set(true);
                        return null;
                    },
                    value -> callbackInvoked.set(true),
                    exception -> callbackInvoked.set(true)
            )));

            assertTrue(started.await(5, TimeUnit.SECONDS));

            service.shutdown();

            assertFalse(service.awaitTermination(
                    200,
                    TimeUnit.MILLISECONDS
            ));

            assertFalse(operationCompleted.get());

        } finally {
            release.countDown();
        }

        assertTrue(service.awaitTermination(5, TimeUnit.SECONDS));

        assertFalse(runOnFxThread(service::isBusy));
        assertTrue(operationCompleted.get());
        assertFalse(callbackInvoked.get());
    }
}