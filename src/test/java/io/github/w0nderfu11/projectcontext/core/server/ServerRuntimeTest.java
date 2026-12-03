package io.github.w0nderfu11.projectcontext.core.server;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.w0nderfu11.projectcontext.core.services.projects.ListProjectsService;
import io.github.w0nderfu11.projectcontext.core.services.ping.PingService;
import io.github.w0nderfu11.projectcontext.core.services.search.files.SearchFileService;
import io.github.w0nderfu11.projectcontext.core.services.metadata.GetFileMetadataService;
import io.github.w0nderfu11.projectcontext.core.services.reading.BatchReadService;
import io.github.w0nderfu11.projectcontext.core.services.reading.ReadFileService;
import io.github.w0nderfu11.projectcontext.core.services.tree.GetCurrentTreeService;
import io.github.w0nderfu11.projectcontext.core.mcp.transport.McpHttpTransport;
import io.github.w0nderfu11.projectcontext.core.mcp.ProjectContextMcpServer;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.BatchReadRangeTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.BatchReadTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.GetAccessPolicyTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.GetCurrentTreeTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.GetFileMetadataTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.ListProjectsTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.PingTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.ReadFileRangeTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.ReadFileTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.SearchContentTool;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.SearchTool;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import org.eclipse.jetty.util.component.LifeCycle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

import static io.github.w0nderfu11.projectcontext.core.services.search.content.SearchContentTestSupport.createWithClock;
import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.callTool;
import static io.github.w0nderfu11.projectcontext.core.server.McpTestClient.initializeSession;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

class ServerRuntimeTest {

    private static final String HOST = "127.0.0.1";

    @TempDir
    Path tempDir;

    @Test
    void shouldStopWithOpenSseConnectionAndStartAgainOnSamePort()
            throws Exception {

        McpHttpTransport transport = new McpHttpTransport();
        int port;

        try (ServerRuntime runtime =
                     createRuntime(
                             0,
                             transport,
                             System::nanoTime
                     );
             HttpClient client = HttpClient.newHttpClient()) {

            runtime.start();
            port = runtime.localPort();

            URI endpoint = URI.create(
                    "http://" + HOST + ":" + port + "/mcp"
            );

            String sessionId = initializeSession(client, endpoint);
            CountDownLatch headersReceived = new CountDownLatch(1);

            CompletableFuture<HttpResponse<String>> stream =
                    client.sendAsync(
                            HttpRequest.newBuilder(endpoint)
                                    .header("Accept", "text/event-stream")
                                    .header("Mcp-Session-Id", sessionId)
                                    .GET()
                                    .build(),
                            response -> {
                                headersReceived.countDown();

                                return HttpResponse.BodySubscribers.ofString(
                                        StandardCharsets.UTF_8
                                );
                            }
                    );

            try {
                awaitListeningStream(
                        transport,
                        headersReceived
                );

                assertFalse(stream.isDone());

                runtime.close();

                HttpResponse<String> response = stream.get(
                        5,
                        TimeUnit.SECONDS
                );

                assertEquals(200, response.statusCode());

                assertTrue(
                        response.headers()
                                .firstValue("Content-Type")
                                .orElseThrow()
                                .contains("text/event-stream")
                );

                assertTrue(
                        response.body()
                                .contains("notifications/tools/list_changed")
                );

                assertFalse(runtime.isRunning());

            } finally {
                stream.cancel(true);
            }
        }

        try (ServerRuntime restarted =
                     createRuntime(
                             port,
                             new McpHttpTransport(),
                             System::nanoTime
                     )) {

            restarted.start();

            assertEquals(port, restarted.localPort());

            assertEquals(
                    "hello from Project Context",
                    callTool(port, "ping")
                            .required("message")
                            .textValue()
            );
        }
    }

    @Test
    void shouldCompleteActiveToolCallDuringGracefulShutdown()
            throws Exception {

        Files.writeString(
                tempDir.resolve("example.txt"),
                "expected match"
        );

        CountDownLatch searchEntered = new CountDownLatch(1);
        CountDownLatch releaseSearch = new CountDownLatch(1);
        CountDownLatch jettyStopping = new CountDownLatch(1);

        McpHttpTransport transport = new McpHttpTransport();

        LongSupplier clock = () -> {
            searchEntered.countDown();

            try {
                if (!releaseSearch.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException(
                            "Search was not released"
                    );
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();

                throw new IllegalStateException(
                        "Search was interrupted",
                        e
                );
            }

            return System.nanoTime();
        };

        try (ServerRuntime runtime =
                     createRuntime(
                             0,
                             transport,
                             clock
                     );
             ExecutorService executor =
                     Executors.newFixedThreadPool(2)) {

            runtime.start();
            int port = runtime.localPort();

            transport.handler()
                    .getServer()
                    .addEventListener(new LifeCycle.Listener() {
                        @Override
                        public void lifeCycleStopping(LifeCycle event) {
                            jettyStopping.countDown();
                        }
                    });

            Future<JsonNode> result = executor.submit(
                    () -> callTool(
                            port,
                            "search_content",
                            Map.of(
                                    "projectName", "project",
                                    "query", "expected",
                                    "extensions", List.of("txt")
                            )
                    )
            );

            Future<Void> stopped;

            try {
                assertTrue(
                        searchEntered.await(5, TimeUnit.SECONDS)
                );

                stopped = executor.submit(() -> {
                    runtime.close();
                    return null;
                });

                assertTrue(
                        jettyStopping.await(5, TimeUnit.SECONDS)
                );

                assertFalse(result.isDone());
                assertFalse(stopped.isDone());

            } finally {
                releaseSearch.countDown();
            }

            JsonNode content = result.get(
                    5,
                    TimeUnit.SECONDS
            );

            assertEquals(
                    "expected match",
                    content.requiredAt("/files/0/matches/0/lineContent")
                            .textValue()
            );

            stopped.get(5, TimeUnit.SECONDS);

            assertFalse(runtime.isRunning());
        }
    }

    private static void awaitListeningStream(
            McpHttpTransport transport,
            CountDownLatch headersReceived
    ) throws InterruptedException {

        long started = System.nanoTime();

        do {
            transport.transport()
                    .notifyClients(
                            "notifications/tools/list_changed",
                            Map.of()
                    )
                    .block(Duration.ofSeconds(2));

            if (headersReceived.await(100, TimeUnit.MILLISECONDS)) {
                return;
            }

        } while (System.nanoTime() - started < TimeUnit.SECONDS.toNanos(5));

        fail("SSE response headers were not received");
    }

    private ServerRuntime createRuntime(
            int port,
            McpHttpTransport transport,
            LongSupplier clock
    ) throws IOException {

        ProjectRegistry registry = new ProjectRegistry(
                Map.of("project", tempDir)
        );

        PolicyConfiguration configuration =
                PolicyConfiguration.empty();

        ProjectAccessPolicy accessPolicy =
                new ProjectAccessPolicy(
                        registry,
                        configuration
                );

        ReadFileService readFileService =
                new ReadFileService(
                        registry,
                        accessPolicy
                );

        BatchReadService batchReadService =
                new BatchReadService(readFileService);

        ProjectContextMcpServer mcpServer =
                new ProjectContextMcpServer(
                        transport,
                        new PingTool(new PingService()),
                        new ListProjectsTool(
                                new ListProjectsService(registry)
                        ),
                        new ReadFileTool(readFileService),
                        new ReadFileRangeTool(readFileService),
                        new BatchReadTool(batchReadService),
                        new BatchReadRangeTool(batchReadService),
                        new GetCurrentTreeTool(
                                new GetCurrentTreeService(
                                        registry,
                                        accessPolicy
                                )
                        ),
                        new SearchTool(
                                new SearchFileService(
                                        registry,
                                        accessPolicy
                                )
                        ),
                        new GetAccessPolicyTool(configuration),
                        new GetFileMetadataTool(
                                new GetFileMetadataService(
                                        registry,
                                        accessPolicy
                                )
                        ),
                        new SearchContentTool(
                                createWithClock(
                                        registry,
                                        accessPolicy,
                                        clock
                                )
                        )
                );

        return new ServerRuntime(
                new JettyServer(
                        HOST,
                        port,
                        transport.handler()
                ),
                mcpServer
        );
    }
}