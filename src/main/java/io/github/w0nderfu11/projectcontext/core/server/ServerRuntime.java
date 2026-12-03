package io.github.w0nderfu11.projectcontext.core.server;

import io.github.w0nderfu11.projectcontext.core.mcp.ProjectContextMcpServer;

import java.util.Objects;

final class ServerRuntime implements AutoCloseable {

    private final JettyServer jettyServer;
    private final ProjectContextMcpServer mcpServer;

    private boolean jettyStopped;
    private boolean mcpClosed;

    ServerRuntime(
            JettyServer jettyServer,
            ProjectContextMcpServer mcpServer
    ) {
        this.jettyServer = Objects.requireNonNull(
                jettyServer,
                "jettyServer must not be null"
        );

        this.mcpServer = Objects.requireNonNull(
                mcpServer,
                "mcpServer must not be null"
        );
    }

    void start() throws Exception {
        jettyServer.start();
    }

    boolean isRunning() {
        return jettyServer.isRunning();
    }

    int localPort() {
        return jettyServer.localPort();
    }

    void join() throws InterruptedException {
        jettyServer.join();
    }

    @Override
    public void close() throws Exception {
        Exception failure = null;

        if (!mcpClosed) {
            try {
                mcpServer.close();
                mcpClosed = true;
            } catch (Exception e) {
                failure = e;
            }
        }

        if (!jettyStopped) {
            try {
                jettyServer.stop();
                jettyStopped = true;
            } catch (Exception e) {
                if (failure == null) {
                    failure = e;
                } else {
                    failure.addSuppressed(e);
                }
            }
        }

        if (failure != null) {
            throw failure;
        }
    }
}