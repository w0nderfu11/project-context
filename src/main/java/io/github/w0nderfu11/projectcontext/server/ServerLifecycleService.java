package io.github.w0nderfu11.projectcontext.server;

import io.github.w0nderfu11.projectcontext.application.ListProjectsService;
import io.github.w0nderfu11.projectcontext.application.PingService;
import io.github.w0nderfu11.projectcontext.application.SearchService;
import io.github.w0nderfu11.projectcontext.application.contentsearch.SearchContentService;
import io.github.w0nderfu11.projectcontext.application.metadata.GetFileMetadataService;
import io.github.w0nderfu11.projectcontext.application.reading.BatchReadService;
import io.github.w0nderfu11.projectcontext.application.reading.ReadFileService;
import io.github.w0nderfu11.projectcontext.application.tree.GetCurrentTreeService;
import io.github.w0nderfu11.projectcontext.mcp.McpHttpTransport;
import io.github.w0nderfu11.projectcontext.mcp.ProjectContextMcpServer;
import io.github.w0nderfu11.projectcontext.mcp.tools.BatchReadRangeTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.BatchReadTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.GetAccessPolicyTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.GetCurrentTreeTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.GetFileMetadataTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.ListProjectsTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.PingTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.ReadFileRangeTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.ReadFileTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.SearchContentTool;
import io.github.w0nderfu11.projectcontext.mcp.tools.SearchTool;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.server.enums.ServerState;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Objects;

public final class ServerLifecycleService implements AutoCloseable {

    private static final Logger log =
            LoggerFactory.getLogger(ServerLifecycleService.class);

    private static final String HOST = "127.0.0.1";

    private final Path configurationDirectory;
    private final Thread shutdownHook = new Thread(
            this::stopAtShutdown,
            "project-context-shutdown"
    );

    private volatile ServerState state = ServerState.STOPPED;
    private volatile int localPort = -1;

    private ServerRuntime runtime;

    public ServerLifecycleService(Path configurationDirectory) {
        this.configurationDirectory = Objects.requireNonNull(
                configurationDirectory,
                "configurationDirectory must not be null"
        );
    }

    public synchronized void start(int port) throws Exception {
        validatePort(port);

        if (runtime != null) {
            throw new IllegalStateException(
                    "Existing server runtime must be stopped before starting"
            );
        }

        state = ServerState.STARTING;

        log.debug("Starting server runtime on {}:{}", HOST, port);

        try {
            runtime = createRuntime(port);
            Runtime.getRuntime().addShutdownHook(shutdownHook);
            runtime.start();

            if (!runtime.isRunning()) {
                throw new IllegalStateException(
                        "Server runtime did not start"
                );
            }

            localPort = runtime.localPort();
            state = ServerState.RUNNING;

            log.info("Server runtime started on {}:{}", HOST, localPort);

        } catch (Exception e) {
            cleanupFailedStartup(e);

            localPort = -1;
            state = ServerState.FAILED;

            log.error("Failed to start server runtime", e);

            throw e;
        }
    }

    public synchronized void stop() throws Exception {
        if (runtime == null) {
            localPort = -1;
            state = ServerState.STOPPED;
            return;
        }

        state = ServerState.STOPPING;
        localPort = -1;

        log.debug("Stopping server runtime");

        try {
            closeRuntime();
            state = ServerState.STOPPED;

            log.info("Server runtime stopped");

        } catch (Exception e) {
            state = ServerState.FAILED;

            log.error("Failed to stop server runtime", e);

            throw e;
        }
    }

    public synchronized void restart(int port) throws Exception {
        validatePort(port);

        stop();
        start(port);
    }

    public ServerState getState() {
        return state;
    }

    public int localPort() {
        return localPort;
    }

    public void join() throws InterruptedException {
        ServerRuntime currentRuntime;

        synchronized (this) {
            currentRuntime = runtime;
        }

        if (currentRuntime != null) {
            currentRuntime.join();
        }
    }

    @Override
    public void close() throws Exception {
        stop();
    }

    private void stopAtShutdown() {
        try {
            stop();
        } catch (Exception e) {
            log.error("JVM shutdown could not stop the server runtime", e);
        }
    }

    private void closeRuntime() throws Exception {
        runtime.close();
        runtime = null;

        try {
            Runtime.getRuntime().removeShutdownHook(shutdownHook);
        } catch (IllegalStateException e) {
            log.debug("JVM shutdown is already in progress");
        }
    }

    private ServerRuntime createRuntime(int port) throws IOException {
        ProjectRegistry projectRegistry = loadProjectRegistry(
                configurationDirectory.resolve("projects.json")
        );

        PolicyConfiguration configuration = loadPolicyConfiguration(
                projectRegistry,
                configurationDirectory.resolve("policy.json")
        );

        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(
                projectRegistry,
                configuration
        );

        PingService pingService = new PingService();

        ListProjectsService listProjectsService =
                new ListProjectsService(projectRegistry);

        ReadFileService readFileService =
                new ReadFileService(
                        projectRegistry,
                        accessPolicy
                );

        BatchReadService batchReadService =
                new BatchReadService(readFileService);

        GetCurrentTreeService getCurrentTreeService =
                new GetCurrentTreeService(
                        projectRegistry,
                        accessPolicy
                );

        GetFileMetadataService getFileMetadataService =
                new GetFileMetadataService(
                        projectRegistry,
                        accessPolicy
                );

        SearchService searchService =
                new SearchService(
                        projectRegistry,
                        accessPolicy
                );

        SearchContentService searchContentService =
                new SearchContentService(
                        projectRegistry,
                        accessPolicy
                );

        PingTool pingTool =
                new PingTool(pingService);

        ListProjectsTool listProjectsTool =
                new ListProjectsTool(listProjectsService);

        ReadFileTool readFileTool =
                new ReadFileTool(readFileService);

        ReadFileRangeTool readFileRangeTool =
                new ReadFileRangeTool(readFileService);

        BatchReadTool batchReadTool =
                new BatchReadTool(batchReadService);

        BatchReadRangeTool batchReadRangeTool =
                new BatchReadRangeTool(batchReadService);

        GetCurrentTreeTool getCurrentTreeTool =
                new GetCurrentTreeTool(getCurrentTreeService);

        GetFileMetadataTool getFileMetadataTool =
                new GetFileMetadataTool(getFileMetadataService);

        SearchTool searchTool =
                new SearchTool(searchService);

        SearchContentTool searchContentTool =
                new SearchContentTool(searchContentService);

        GetAccessPolicyTool getAccessPolicyTool =
                new GetAccessPolicyTool(configuration);

        McpHttpTransport transport = new McpHttpTransport();

        JettyServer jettyServer = new JettyServer(
                HOST,
                port,
                transport.handler(),
                false
        );

        ProjectContextMcpServer mcpServer =
                new ProjectContextMcpServer(
                        transport,
                        pingTool,
                        listProjectsTool,
                        readFileTool,
                        readFileRangeTool,
                        batchReadTool,
                        batchReadRangeTool,
                        getCurrentTreeTool,
                        searchTool,
                        getAccessPolicyTool,
                        getFileMetadataTool,
                        searchContentTool
                );

        return new ServerRuntime(
                jettyServer,
                mcpServer
        );
    }

    private void cleanupFailedStartup(Exception failure) {
        if (runtime == null) {
            return;
        }

        try {
            closeRuntime();

        } catch (Exception e) {
            failure.addSuppressed(e);
        }
    }

    static ProjectRegistry loadProjectRegistry(
            Path configurationPath
    ) throws IOException {

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(configurationPath);

        ProjectConfiguration configuration = store.load();

        return new ProjectRegistry(
                configuration.toProjectPaths()
        );
    }

    static PolicyConfiguration loadPolicyConfiguration(
            ProjectRegistry projectRegistry,
            Path configurationPath
    ) throws IOException {

        PolicyConfigurationStore store =
                new PolicyConfigurationStore(
                        projectRegistry,
                        configurationPath
                );

        return store.load();
    }

    private static void validatePort(int port) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException(
                    "port must be between 0 and 65535"
            );
        }
    }
}
