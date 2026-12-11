package io.github.w0nderfu11.projectcontext.gui;

import javafx.application.Platform;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class JavaFxTestSupport implements BeforeEachCallback {

    @Override
    public void beforeEach(ExtensionContext context) {
        context.getRoot()
                .getStore(ExtensionContext.Namespace.create(
                        JavaFxTestSupport.class
                ))
                .getOrComputeIfAbsent(
                        Toolkit.class,
                        key -> new Toolkit(),
                        Toolkit.class
                );
    }

    public static <T> T runOnFxThread(Callable<T> operation)
            throws Exception {

        FutureTask<T> task = new FutureTask<>(operation);

        Platform.runLater(task);

        return task.get(5, TimeUnit.SECONDS);
    }

    private static final class Toolkit implements AutoCloseable {

        private Toolkit() {
            CompletableFuture<Void> initialized =
                    new CompletableFuture<>();

            Platform.startup(() -> {
                Platform.setImplicitExit(false);
                initialized.complete(null);
            });

            initialized.orTimeout(
                    10,
                    TimeUnit.SECONDS
            ).join();
        }

        @Override
        public void close() {
            Platform.exit();
        }
    }
}