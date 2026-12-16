package io.github.w0nderfu11.projectcontext.gui.service;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.concurrent.Task;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BackgroundOperationService {
    private static final Logger log = LoggerFactory.getLogger(BackgroundOperationService.class);

    private final CompletableFuture<Void> termination = new CompletableFuture<>();

    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            1,
            1,
            0,
            TimeUnit.MILLISECONDS,
            new LinkedBlockingQueue<>(),
            Thread.ofPlatform()
                    .name("project-context-background")
                    .daemon(false)
                    .factory()) {
        @Override
        protected void terminated() {
            termination.complete(null);
        }
    };

    private volatile boolean interruptible;

    private final ReadOnlyBooleanWrapper busy = new ReadOnlyBooleanWrapper(false);

    public boolean isBusy() {
        return busy.get();
    }

    public ReadOnlyBooleanProperty busyProperty() {
        return busy.getReadOnlyProperty();
    }

    public <T> boolean execute(
            Callable<T> operation, Consumer<? super T> onSuccess, Consumer<? super Throwable> onFailure) {
        return execute(operation, onSuccess, onFailure, false);
    }

    public <T> boolean execute(Callable<T> operation, Consumer<? super T> onSuccess,
            Consumer<? super Throwable> onFailure, boolean interruptible) {
        if (!Platform.isFxApplicationThread()) {
            throw new IllegalStateException("Operations must be submitted from the JavaFX Application Thread");
        }

        Objects.requireNonNull(operation, "operation must not be null");
        Objects.requireNonNull(onSuccess, "onSuccess must not be null");
        Objects.requireNonNull(onFailure, "onFailure must not be null");

        if (isBusy() || executor.isShutdown()) {
            return false;
        }

        Task<T> task = createTask(operation, onSuccess, onFailure);
        this.interruptible = interruptible;
        busy.set(true);

        boolean submitted = false;

        try {
            executor.execute(task);
            submitted = true;
            return true;
        } catch (RejectedExecutionException exception) {
            return false;
        } finally {
            if (!submitted) {
                busy.set(false);
            }
        }
    }

    public void shutdown() {
        executor.shutdown();
    }

    public CompletableFuture<Void> shutdown(long graceMillis) {
        shutdown();

        if (interruptible && !termination.isDone()) {
            termination.copy()
                    .orTimeout(graceMillis, TimeUnit.MILLISECONDS)
                    .exceptionallyAsync(exception -> {
                        if (termination.isDone()) {
                            return null;
                        }

                        log.warn("Requesting cancellation of the background operation");

                        for (Runnable pending : executor.shutdownNow()) {
                            if (pending instanceof Task<?> task) {
                                task.cancel(false);
                            }
                        }

                        return null;
                    });
        }

        return termination.copy();
    }

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        return executor.awaitTermination(timeout, unit);
    }

    private void complete(Runnable callback) {
        try {
            callback.run();
        } finally {
            busy.set(false);
        }
    }

    private <T> Task<T> createTask(
            Callable<T> operation, Consumer<? super T> onSuccess, Consumer<? super Throwable> onFailure) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return operation.call();
            }
        };

        task.setOnSucceeded(event -> complete(() -> {
            if (!executor.isShutdown()) {
                onSuccess.accept(task.getValue());
            }
        }));

        task.setOnFailed(event -> complete(() -> {
            if (executor.isShutdown()) {
                log.error("Background operation failed during shutdown", task.getException());
            } else {
                onFailure.accept(task.getException());
            }
        }));

        task.setOnCancelled(event -> busy.set(false));

        return task;
    }
}
