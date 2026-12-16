package io.github.w0nderfu11.projectcontext.core.mcp;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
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
import io.github.w0nderfu11.projectcontext.core.mcp.transport.McpEndpoint;
import io.github.w0nderfu11.projectcontext.core.mcp.transport.McpHttpTransport;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.server.JettyServer;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimits;
import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalLimits;
import io.github.w0nderfu11.projectcontext.core.services.metadata.GetFileMetadataService;
import io.github.w0nderfu11.projectcontext.core.services.ping.PingService;
import io.github.w0nderfu11.projectcontext.core.services.projects.ListProjectsService;
import io.github.w0nderfu11.projectcontext.core.services.reading.BatchReadService;
import io.github.w0nderfu11.projectcontext.core.services.reading.ReadFileService;
import io.github.w0nderfu11.projectcontext.core.services.search.content.SearchContentService;
import io.github.w0nderfu11.projectcontext.core.services.search.files.SearchFileService;
import io.github.w0nderfu11.projectcontext.core.services.tree.GetCurrentTreeService;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.AccessDeniedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntry;
import java.nio.file.attribute.AclEntryPermission;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@SuppressWarnings("UnnecessaryUnicodeEscape")
class ProjectContextMcpServerTest {
    private static final String VERSION_RESOURCE = "/project-context.properties";
    private static final String VERSION_PROPERTY = "project.version";

    @TempDir
    Path tempDir;

    @Test
    void shouldCreateAndCloseMcpServer() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        assertDoesNotThrow(() -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool,
                readFileRangeTool, batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool()).close());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullTransport() throws IOException {
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(null, pingTool, listProjectsTool, readFileTool, readFileRangeTool,
                        batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("transport must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullPingTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, null, listProjectsTool, readFileTool, readFileRangeTool,
                        batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("pingTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullListProjectsTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, null, readFileTool, readFileRangeTool,
                        batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("listProjectsTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullReadFileTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, null, readFileRangeTool,
                        batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("readFileTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullReadFileRangeTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool, null,
                        batchReadTool, batchReadRangeTool, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("readFileRangeTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullBatchReadTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool,
                        readFileRangeTool, null, batchReadRangeTool, getCurrentTreeTool, searchTool,
                        getAccessPolicyTool(), getFileMetadataTool(), searchContentTool()));

        assertEquals("batchReadTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullBatchReadRangeTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool,
                        readFileRangeTool, batchReadTool, null, getCurrentTreeTool, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("batchReadRangeTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullGetCurrentTreeTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        SearchTool searchTool = searchTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool,
                        readFileRangeTool, batchReadTool, batchReadRangeTool, null, searchTool, getAccessPolicyTool(),
                        getFileMetadataTool(), searchContentTool()));

        assertEquals("getCurrentTreeTool must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("resource")
    void shouldRejectNullSearchTool() throws IOException {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();

        NullPointerException exception = assertThrows(NullPointerException.class,
                () -> new ProjectContextMcpServer(transport, pingTool, listProjectsTool, readFileTool,
                        readFileRangeTool, batchReadTool, batchReadRangeTool, getCurrentTreeTool, null,
                        getAccessPolicyTool(), getFileMetadataTool(), searchContentTool()));

        assertEquals("searchTool must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullGetAccessPolicyTool() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> {
            try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                    new McpHttpTransport(), new PingTool(new PingService()), listProjectsTool(),
                    readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                    getCurrentTreeTool(), searchTool(), null, getFileMetadataTool(), searchContentTool())) {
                fail("Expected constructor to reject the null tool");
            }
        });

        assertEquals("getAccessPolicyTool must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullGetFileMetadataTool() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> {
            try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                    new McpHttpTransport(), new PingTool(new PingService()), listProjectsTool(),
                    readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                    getCurrentTreeTool(), searchTool(), getAccessPolicyTool(), null, searchContentTool())) {
                fail("Expected constructor to reject the null tool");
            }
        });

        assertEquals("getFileMetadataTool must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectNullSearchContentTool() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> {
            try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                    new McpHttpTransport(), new PingTool(new PingService()), listProjectsTool(),
                    readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                    getCurrentTreeTool(), searchTool(), getAccessPolicyTool(), getFileMetadataTool(), null)) {
                fail("Expected constructor to reject the null tool");
            }
        });

        assertEquals("searchContentTool must not be null", exception.getMessage());
    }

    @Test
    void shouldInitializeMcpServerOverHttp() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    HttpResponse<String> response = client.send(
                            initializeRequest(endpoint), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("\"project-context\""));
                    assertTrue(response.body().contains("\"" + projectVersion() + "\""));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldRejectOriginBeforeCreatingOrDeletingSession() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = createServer(transport, searchTool())) {
            JettyServer server = new JettyServer("127.0.0.1", 0, transport.handler());

            try (HttpClient client = HttpClient.newHttpClient()) {
                server.start();

                URI endpoint = endpoint(server);

                HttpRequest initialize = HttpRequest.newBuilder(initializeRequest(endpoint), (name, value) -> true)
                        .header("Origin", "https://example.com")
                        .build();

                HttpResponse<String> denied = client.send(initialize, HttpResponse.BodyHandlers.ofString());

                assertEquals(403, denied.statusCode());
                assertTrue(denied.headers().firstValue("Mcp-Session-Id").isEmpty());

                String sessionId = initializeSession(client, endpoint);

                HttpResponse<String> delete = client.send(
                        HttpRequest.newBuilder(endpoint).header("Mcp-Session-Id", sessionId)
                                .header("Origin", "https://example.com")
                                .DELETE()
                                .build(),
                        HttpResponse.BodyHandlers.ofString());

                assertEquals(403, delete.statusCode());

                HttpResponse<String> ping = client.send(toolRequest(endpoint, sessionId,
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": 2,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "ping",
                                    "arguments": {}
                                  }
                                }
                                """),
                        HttpResponse.BodyHandlers.ofString());

                assertEquals(200, ping.statusCode());
                assertTrue(ping.body().contains("hello from Project Context"));
            } finally {
                server.stop();
            }
        }
    }

    @Test
    void shouldCallPingToolOverHttp() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    HttpResponse<String> pingResponse = client.send(toolRequest(endpoint, sessionId,
                                    """
                                    {
                                      "jsonrpc": "2.0",
                                      "id": 2,
                                      "method": "tools/call",
                                      "params": {
                                        "name": "ping",
                                        "arguments": {}
                                      }
                                    }
                                    """),
                            HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, pingResponse.statusCode());
                    assertTrue(pingResponse.body().contains("hello from Project Context"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallListProjectsToolOverHttp() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    HttpResponse<String> response = client.send(toolRequest(endpoint, sessionId,
                                    """
                                    {
                                      "jsonrpc": "2.0",
                                      "id": 3,
                                      "method": "tools/call",
                                      "params": {
                                        "name": "list_projects",
                                        "arguments": {}
                                      }
                                    }
                                    """),
                            HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("project"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallReadFileToolOverHttp() throws Exception {
        Path file = Files.writeString(tempDir.resolve("Example.java"),
                """
                public class Example {

                    public void execute() {
                        System.out.println("hello");
                    }
                }
                """);

        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 4,
                              "method": "tools/call",
                              "params": {
                                "name": "read_file",
                                "arguments": {
                                  "projectName": "project",
                                  "filePath": "%s"
                                }
                              }
                            }
                            """.formatted(jsonPath(file.toRealPath()));

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("public class Example"));
                    assertTrue(response.body().contains("System.out.println"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallReadFileRangeToolOverHttp() throws Exception {
        Path file = Files.writeString(tempDir.resolve("Example.java"), "first\nsecond\nthird\nfourth");
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 7,
                              "method": "tools/call",
                              "params": {
                                "name": "read_file_range",
                                "arguments": {
                                  "projectName": "project",
                                  "filePath": "%s",
                                  "startLine": 2.0,
                                  "endLine": 3e0
                                }
                              }
                            }
                            """.formatted(jsonPath(file.toRealPath()));

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("second\\nthird"));
                    assertFalse(response.body().contains("fourth"));
                    assertTrue(response.body().contains("\"isError\":false"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallGetCurrentTreeToolOverHttp() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("src"));
        Path nestedDirectory = Files.createDirectory(directory.resolve("main"));
        Path file = Files.createFile(directory.resolve("Example.java"));
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 5,
                              "method": "tools/call",
                              "params": {
                                "name": "get_current_tree",
                                "arguments": {
                                  "projectName": "project",
                                  "directoryPath": "%s"
                                }
                              }
                            }
                            """.formatted(jsonPath(directory.toRealPath()));

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());

                    JsonNode result = responseResult(response);
                    JsonNode output = result.required("structuredContent");

                    assertFalse(result.required("isError").booleanValue());
                    assertFalse(output.required("truncated").booleanValue());
                    assertTrue(output.required("limitReasons").isArray());
                    assertTrue(output.required("limitReasons").isEmpty());
                    assertEquals(0, output.requiredAt("/skipped/inaccessibleDirectories").intValue());
                    assertEquals(0, output.requiredAt("/skipped/unclassifiedEntries").intValue());
                    assertEquals(output, new ObjectMapper().readTree(result.requiredAt("/content/0/text").textValue()));

                    assertTrue(response.body().contains(jsonPath(nestedDirectory.toRealPath())));
                    assertTrue(response.body().contains(jsonPath(file.toRealPath())));
                    assertTrue(response.body().contains("DIRECTORY"));
                    assertTrue(response.body().contains("FILE"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldReturnPartialSearchAsSuccessOverHttp() throws Exception {
        Path root = tempDir.toRealPath();
        Files.createFile(root.resolve("ExampleA.java"));
        Files.createFile(root.resolve("ExampleB.java"));

        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        SearchTool tool = new SearchTool(
                new SearchFileService(registry, new ProjectAccessPolicy(registry, PolicyConfiguration.empty()),
                        new ListingLimits(1, 1024, TraversalLimits.DEFAULT)));

        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = createServer(transport, tool)) {
            JettyServer server = new JettyServer("127.0.0.1", 0, transport.handler());

            try (HttpClient client = HttpClient.newHttpClient()) {
                server.start();

                URI endpoint = endpoint(server);
                String sessionId = initializeSession(client, endpoint);
                HttpResponse<String> response = client.send(toolRequest(endpoint, sessionId,
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": 2,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "search",
                                    "arguments": {
                                      "projectName": "project",
                                      "fileName": "example",
                                      "extension": "java"
                                    }
                                  }
                                }
                                """),
                        HttpResponse.BodyHandlers.ofString());

                JsonNode result = responseResult(response);
                JsonNode output = result.required("structuredContent");

                assertFalse(result.required("isError").booleanValue());
                assertEquals(1, output.required("paths").size());
                assertTrue(output.required("truncated").booleanValue());
                assertEquals("RESULT_LIMIT", output.requiredAt("/limitReasons/0").textValue());
            } finally {
                server.stop();
            }
        }
    }

    @Test
    void shouldHideDeletedProjectRootInSearchErrorOverHttp() throws Exception {
        Path root = Files.createDirectory(tempDir.toRealPath().resolve("private-project-root"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        SearchTool searchTool = new SearchTool(new SearchFileService(registry));
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = createServer(transport, searchTool)) {
            JettyServer server = new JettyServer("127.0.0.1", 0, transport.handler());

            try (HttpClient client = HttpClient.newHttpClient()) {
                server.start();

                URI endpoint = endpoint(server);
                String sessionId = initializeSession(client, endpoint);

                Files.delete(root);

                HttpResponse<String> response = client.send(toolRequest(endpoint, sessionId,
                                """
                                {
                                  "jsonrpc": "2.0",
                                  "id": 2,
                                  "method": "tools/call",
                                  "params": {
                                    "name": "search",
                                    "arguments": {
                                      "projectName": "project",
                                      "fileName": "example",
                                      "extension": "java"
                                    }
                                  }
                                }
                                """),
                        HttpResponse.BodyHandlers.ofString());

                JsonNode result = responseResult(response);

                assertTrue(result.required("isError").booleanValue());
                assertFalse(result.hasNonNull("structuredContent"));
                assertEquals(
                        "Unable to search the requested directory", result.requiredAt("/content/0/text").textValue());

                assertFalse(response.body().contains("private-project-root"));
                assertFalse(response.body().contains("NoSuchFileException"));
            } finally {
                server.stop();
            }
        }
    }

    @Test
    void shouldCallSearchToolOverHttp() throws Exception {
        Path directory = Files.createDirectories(tempDir.resolve("src/main/java"));
        Path file = Files.createFile(directory.resolve("ProjectContextApplication.java"));
        McpHttpTransport transport = new McpHttpTransport();
        PingTool pingTool = new PingTool(new PingService());
        ListProjectsTool listProjectsTool = listProjectsTool();
        ReadFileTool readFileTool = readFileTool();
        ReadFileRangeTool readFileRangeTool = readFileRangeTool();
        BatchReadTool batchReadTool = batchReadTool();
        BatchReadRangeTool batchReadRangeTool = batchReadRangeTool();
        GetCurrentTreeTool getCurrentTreeTool = getCurrentTreeTool();
        SearchTool searchTool = searchTool();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, pingTool, listProjectsTool,
                readFileTool, readFileRangeTool, batchReadTool, batchReadRangeTool,
                getCurrentTreeTool, searchTool,
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);
                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 6,
                              "method": "tools/call",
                              "params": {
                                "name": "search",
                                "arguments": {
                                  "projectName": "project",
                                  "fileName": "contextapp",
                                  "extension": "java"
                                }
                              }
                            }
                            """;

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());

                    JsonNode result = responseResult(response);
                    JsonNode output = result.required("structuredContent");

                    assertFalse(result.required("isError").booleanValue());
                    assertFalse(output.required("truncated").booleanValue());
                    assertTrue(output.required("limitReasons").isArray());
                    assertTrue(output.required("limitReasons").isEmpty());
                    assertEquals(0, output.requiredAt("/skipped/inaccessibleDirectories").intValue());
                    assertEquals(0, output.requiredAt("/skipped/unclassifiedEntries").intValue());
                    assertEquals(output, new ObjectMapper().readTree(result.requiredAt("/content/0/text").textValue()));

                    assertTrue(response.body().contains(jsonPath(file.toRealPath())));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldExposeRegisteredToolsOverHttp() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);
                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 20,
                              "method": "tools/list",
                              "params": {}
                            }
                            """;

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    JsonNode tools = responseResult(response).required("tools");
                    long searchContentCount = tools.valueStream()
                            .map(tool -> tool.required("name").textValue())
                            .filter("search_content"::equals)
                            .count();

                    assertEquals(1, searchContentCount);
                    assertTrue(response.body().contains("\"get_access_policy\""));
                    assertTrue(response.body().contains("\"get_file_metadata\""));
                    assertTrue(response.body().contains("\"read_files\""));
                    assertTrue(response.body().contains("\"read_file_ranges\""));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldGetFileMetadataAndRejectExcludedFileOverHttp() throws Exception {
        Path root = tempDir.toRealPath();
        Path file = Files.writeString(root.resolve("example.txt"), "test");
        Path excluded = Files.createFile(root.resolve("secret.txt"));
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);
                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": %d,
                              "method": "tools/call",
                              "params": {
                                "name": "get_file_metadata",
                                "arguments": {"projectName": "project", "filePath": "%s"}
                              }
                            }
                            """;

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody.formatted(21, jsonPath(file))),
                            HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("\"isError\":false"));
                    assertTrue(response.body().contains("\"filePath\":\"" + jsonPath(file) + "\""));
                    assertTrue(response.body().contains("\"sizeBytes\":4"));
                    assertTrue(response.body().contains(
                            "\"lastModified\":\"" + Files.getLastModifiedTime(file).toInstant() + "\""));

                    HttpResponse<String> denied = client.send(
                            toolRequest(endpoint, sessionId, requestBody.formatted(22, jsonPath(excluded))),
                            HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, denied.statusCode());
                    assertFalse(denied.body().contains("\"structuredContent\""));
                    assertTrue(denied.body().contains("\"isError\":true"));
                    assertTrue(denied.body().contains("Access denied by PROJECT FILE_NAME rule: secret.txt"));
                    assertFalse(denied.body().contains("\"sizeBytes\""));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallGetAccessPolicyToolOverHttp() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);
                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 20,
                              "method": "tools/call",
                              "params": {
                                "name": "get_access_policy",
                                "arguments": {}
                              }
                            }
                            """;

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("\"isError\":false"));
                    assertTrue(response.body().contains("\"structuredContent\":{"));
                    assertTrue(response.body().contains("\"projects\":{\"project\":{"));
                    assertTrue(response.body().contains("\"extensions\":[\".log\"]"));
                    assertTrue(response.body().contains("\"fileNames\":[\"secret.txt\"]"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallBatchReadToolOverHttp() throws Exception {
        Path first = Files.writeString(tempDir.resolve("First.java"), "first batch content");
        Path second = Files.writeString(tempDir.resolve("Second.java"), "second batch content");
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 21,
                              "method": "tools/call",
                              "params": {
                                "name": "read_files",
                                "arguments": {
                                  "projectName": "project",
                                  "filePaths": ["%s", "%s"]
                                }
                              }
                            }
                            """.formatted(jsonPath(first.toRealPath()),
                            jsonPath(second.toRealPath()));

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("first batch content"));
                    assertTrue(response.body().contains("second batch content"));
                    assertTrue(response.body().contains("\"isError\":false"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldCallBatchReadRangeToolOverHttp() throws Exception {
        Path file = Files.writeString(tempDir.resolve("Example.java"), "first\nsecond\nthird\nfourth");
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);

                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 22,
                              "method": "tools/call",
                              "params": {
                                "name": "read_file_ranges",
                                "arguments": {
                                  "projectName": "project",
                                  "ranges": [
                                    {
                                      "filePath": "%s",
                                      "startLine": 1e0,
                                      "endLine": 2.0
                                    },
                                    {
                                      "filePath": "%s",
                                      "startLine": 3,
                                      "endLine": 4
                                    }
                                  ]
                                }
                              }
                            }
                            """.formatted(jsonPath(file.toRealPath()),
                            jsonPath(file.toRealPath()));

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    assertEquals(200, response.statusCode());
                    assertTrue(response.body().contains("first\\nsecond"));
                    assertTrue(response.body().contains("third\\nfourth"));
                    assertTrue(response.body().contains("\"isError\":false"));
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    @Test
    void shouldDistinguishDeniedSearchScopeFromSkippedDirectoryOverHttp() throws Exception {
        Path root = tempDir.toRealPath();
        Path directory = Files.createDirectory(root.resolve("blocked.txt"));
        Files.writeString(directory.resolve("invisible.txt"), "X");
        Path visible = Files.writeString(root.resolve("visible.txt"), "X");

        if (root.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            Set<PosixFilePermission> permissions = Files.getPosixFilePermissions(directory);

            try {
                Files.setPosixFilePermissions(directory, Set.of());
                assumeTrue(listingDenied(directory));
                assertDirectoryAccessErrors(directory, visible);
            } finally {
                Files.setPosixFilePermissions(directory, permissions);
            }

            return;
        }

        AclFileAttributeView view = Files.getFileAttributeView(directory, AclFileAttributeView.class);
        assumeTrue(view != null);

        List<AclEntry> original = view.getAcl();
        List<AclEntry> restricted = new ArrayList<>(original);
        restricted.addFirst(AclEntry.newBuilder()
                .setType(AclEntryType.DENY)
                .setPrincipal(view.getOwner())
                .setPermissions(AclEntryPermission.LIST_DIRECTORY)
                .build());

        try {
            view.setAcl(restricted);
            assumeTrue(listingDenied(directory));

            assertDirectoryAccessErrors(directory, visible);
        } finally {
            view.setAcl(original);
        }
    }

    @Test
    void shouldSearchLiteralContentOverHttp() throws Exception {
        Path file = Files.writeString(tempDir.resolve("example.txt"), "first\nA.+\nA12");
        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "a.+",
                  "extensions": ["txt"]
                }
                """);

        assertFalse(result.required("isError").booleanValue());

        JsonNode content = result.required("structuredContent");
        JsonNode files = content.required("files");
        JsonNode matches = files.required(0).required("matches");

        assertEquals(1, files.size());
        assertEquals(file.toRealPath().toString(), files.required(0).required("filePath").textValue());
        assertEquals(1, matches.size());
        assertEquals(2, matches.required(0).required("lineNumber").intValue());
        assertEquals("A.+", matches.required(0).required("lineContent").textValue());
        assertFalse(content.requiredAt("/summary/truncated").booleanValue());
    }

    @Test
    void shouldReportSkippedFilesSeparatelyFromTruncationOverHttp() throws Exception {
        Files.write(tempDir.resolve("invalid.txt"), new byte[] {(byte) 0xC3, 0x28});
        Files.writeString(tempDir.resolve("visible.txt"), "X\n".repeat(30));

        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "X",
                  "extensions": ["txt"]
                }
                """);
        JsonNode summary = result.requiredAt("/structuredContent/summary");

        assertFalse(result.required("isError").booleanValue());
        assertEquals(30, summary.required("totalMatches").intValue());
        assertFalse(summary.required("truncated").booleanValue());
        assertTrue(summary.required("limitReasons").isEmpty());
        assertEquals(1, summary.requiredAt("/skipped/invalidEncodingFiles").intValue());
        assertEquals(0, summary.requiredAt("/skipped/unclassifiedEntries").intValue());
        assertTrue(result.requiredAt("/content/0/text").textValue().endsWith("status: partial"));
    }

    @Test
    void shouldSearchScopedRegexWithNumberedContextOverHttp() throws Exception {
        Path directory = Files.createDirectory(tempDir.resolve("nested"));
        Files.writeString(tempDir.resolve("outside.txt"), "X42");
        Files.writeString(directory.resolve("example.txt"), "x12\nbefore\nX42\nafter");

        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "X[0-9]+",
                  "extensions": ["txt"],
                  "directoryPath": "%s",
                  "matchMode": "REGEX",
                  "caseSensitive": true,
                  "contextLines": 1
                }
                """.formatted(jsonPath(directory.toRealPath())));

        assertFalse(result.required("isError").booleanValue());

        JsonNode content = result.required("structuredContent");
        JsonNode match = content.requiredAt("/files/0/matches/0");

        assertEquals(1, content.requiredAt("/summary/filesScanned").intValue());
        assertEquals(1, content.requiredAt("/summary/totalMatches").intValue());
        assertEquals(3, match.required("lineNumber").intValue());
        assertEquals("X42", match.required("lineContent").textValue());
        assertEquals(1, match.required("contextBefore").size());
        assertEquals(1, match.required("contextAfter").size());
        assertEquals(2, match.requiredAt("/contextBefore/0/lineNumber").intValue());
        assertEquals("before", match.requiredAt("/contextBefore/0/lineContent").textValue());
        assertEquals(4, match.requiredAt("/contextAfter/0/lineNumber").intValue());
        assertEquals("after", match.requiredAt("/contextAfter/0/lineContent").textValue());
    }

    @Test
    void shouldReturnEmptySearchResultsOverHttp() throws Exception {
        Files.writeString(tempDir.resolve("example.txt"), "other");

        JsonNode result = callSearchContent("""
                {"projectName": "project", "query": "missing", "extensions": ["txt"]}
                """);

        assertFalse(result.required("isError").booleanValue());

        JsonNode content = result.required("structuredContent");
        JsonNode files = content.required("files");

        assertTrue(files.isArray());
        assertTrue(files.isEmpty());
        assertEquals(1, content.requiredAt("/summary/filesScanned").intValue());
        assertEquals(0, content.requiredAt("/summary/totalMatches").intValue());
        assertFalse(content.requiredAt("/summary/truncated").booleanValue());
    }

    @Test
    void shouldRejectInvalidSearchArgumentsOverHttp() throws Exception {
        JsonNode result = callSearchContent("""
                {"projectName": "project", "query": "word", "extensions": []}
                """);

        assertTrue(result.required("isError").booleanValue());
        assertFalse(result.hasNonNull("structuredContent"));

        String message = result.requiredAt("/content/0/text").textValue();

        assertTrue(message.contains("Tool (search_content) input validation failed"));
        assertTrue(message.contains("/extensions"));
    }

    @Test
    void shouldExcludeRestrictedSearchFilesOverHttp() throws Exception {
        Files.writeString(tempDir.resolve("secret.txt"), "match private");
        Files.writeString(tempDir.resolve("hidden.log"), "match private");
        Path visible = Files.writeString(tempDir.resolve("visible.txt"), "match public");
        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "match",
                  "extensions": ["txt", "log"]
                }
                """);

        assertFalse(result.required("isError").booleanValue());

        JsonNode content = result.required("structuredContent");

        assertEquals(1, content.requiredAt("/summary/filesScanned").intValue());
        assertEquals(1, content.requiredAt("/summary/totalMatches").intValue());
        assertEquals(visible.toRealPath().toString(), content.requiredAt("/files/0/filePath").textValue());
        assertFalse(result.toString().contains("secret.txt"));
        assertFalse(result.toString().contains("hidden.log"));
        assertFalse(result.toString().contains("match private"));
    }

    @Test
    void shouldRejectContentSearchOutsideProjectOverHttp() throws Exception {
        Path outside = tempDir.toRealPath().getParent();
        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "word",
                  "extensions": ["txt"],
                  "directoryPath": "%s"
                }
                """.formatted(jsonPath(outside)));

        assertTrue(result.required("isError").booleanValue());
        assertEquals(
                "Access to the requested search scope is denied", result.requiredAt("/content/0/text").textValue());
        assertFalse(result.hasNonNull("structuredContent"));
    }

    @Test
    void shouldLimitSerializedSearchResultsOverHttp() throws Exception {
        String line = "X\t\"\\\u0001\u6F22".repeat(800);

        for (int index = 0; index < 4; index++) {
            Files.writeString(tempDir.resolve(index + ".txt"), (line + "\n").repeat(30));
        }

        JsonNode result = callSearchContent("""
                {
                  "projectName": "project",
                  "query": "X",
                  "extensions": ["txt"],
                  "contextLines": 5
                }
                """);

        assertFalse(result.required("isError").booleanValue());

        JsonNode content = result.required("structuredContent");
        byte[] bytes = new ObjectMapper().writeValueAsBytes(content);

        assertTrue(bytes.length > 100_000);
        assertTrue(bytes.length <= 256 * 1024);
        assertTrue(content.requiredAt("/summary/truncated").booleanValue());
        assertEquals("RESPONSE_SIZE_LIMIT", content.requiredAt("/summary/limitReasons/0").textValue());
        assertEquals(line, content.requiredAt("/files/0/matches/0/lineContent").textValue());
    }

    private GetFileMetadataTool getFileMetadataTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir.toRealPath()));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, policyConfiguration());
        GetFileMetadataService service = new GetFileMetadataService(registry, accessPolicy);

        return new GetFileMetadataTool(service);
    }

    private SearchContentTool searchContentTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir.toRealPath()));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, policyConfiguration());
        SearchContentService service = new SearchContentService(registry, accessPolicy);

        return new SearchContentTool(service);
    }

    private GetAccessPolicyTool getAccessPolicyTool() {
        return new GetAccessPolicyTool(policyConfiguration());
    }

    private PolicyConfiguration policyConfiguration() {
        PolicyRules global = new PolicyRules(List.of(), List.of(".log"), List.of(), List.of());
        PolicyRules project = new PolicyRules(List.of("secret.txt"), List.of(), List.of(), List.of());

        return new PolicyConfiguration(global, Map.of("project", project));
    }

    private ListProjectsTool listProjectsTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        ListProjectsService listProjectsService = new ListProjectsService(registry);

        return new ListProjectsTool(listProjectsService);
    }

    private ReadFileTool readFileTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        ReadFileService readFileService = new ReadFileService(registry);

        return new ReadFileTool(readFileService);
    }

    private ReadFileRangeTool readFileRangeTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        ReadFileService readFileService = new ReadFileService(registry);

        return new ReadFileRangeTool(readFileService);
    }

    private BatchReadService batchReadService() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));

        return new BatchReadService(new ReadFileService(registry));
    }

    private BatchReadTool batchReadTool() throws IOException {
        return new BatchReadTool(batchReadService());
    }

    private BatchReadRangeTool batchReadRangeTool() throws IOException {
        return new BatchReadRangeTool(batchReadService());
    }

    private GetCurrentTreeTool getCurrentTreeTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        GetCurrentTreeService getCurrentTreeService = new GetCurrentTreeService(registry);

        return new GetCurrentTreeTool(getCurrentTreeService);
    }

    private SearchTool searchTool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        SearchFileService searchFileService = new SearchFileService(registry);

        return new SearchTool(searchFileService);
    }

    private ProjectContextMcpServer createServer(McpHttpTransport transport, SearchTool searchTool) throws IOException {
        return new ProjectContextMcpServer(transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(), getCurrentTreeTool(),
                searchTool, getAccessPolicyTool(), getFileMetadataTool(), searchContentTool());
    }

    private void assertDirectoryAccessErrors(Path directory, Path visible) throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        Map<String, Object> search = Map.of("projectName", "project", "fileName", "visible", "extension", "txt");
        Map<String, Object> content = Map.of("projectName", "project", "query", "X", "extensions", List.of("txt"));
        JsonNode files = callTool("search", mapper.writeValueAsString(search));
        JsonNode matches = callSearchContent(mapper.writeValueAsString(content));

        assertFalse(files.required("isError").booleanValue());
        assertFalse(matches.required("isError").booleanValue());
        assertEquals(visible.toString(), files.requiredAt("/structuredContent/paths/0").textValue());
        assertEquals(1, matches.requiredAt("/structuredContent/summary/totalMatches").intValue());

        for (JsonNode summary : List.of(
                files.required("structuredContent"), matches.requiredAt("/structuredContent/summary"))) {
            assertFalse(summary.required("truncated").booleanValue());
            assertTrue(summary.required("limitReasons").isEmpty());
            assertEquals(1, summary.requiredAt("/skipped/inaccessibleDirectories").intValue());
            assertEquals(0, summary.requiredAt("/skipped/unclassifiedEntries").intValue());
        }

        Map<String, Map<String, Object>> requests = Map.of(
                "search", search,
                "search_content", content,
                "get_current_tree", Map.of("projectName", "project"));

        for (Map.Entry<String, Map<String, Object>> request : requests.entrySet()) {
            Map<String, Object> arguments = new HashMap<>(request.getValue());
            arguments.put("directoryPath", directory.toString());
            JsonNode error = callTool(request.getKey(), mapper.writeValueAsString(arguments));

            assertTrue(error.required("isError").booleanValue());
            assertFalse(error.toString().contains("blocked.txt"));
            assertFalse(error.toString().contains("AccessDeniedException"));
        }
    }

    private boolean listingDenied(Path directory) throws IOException {
        try (DirectoryStream<Path> ignored = Files.newDirectoryStream(directory)) {
            return false;
        } catch (AccessDeniedException exception) {
            return true;
        }
    }

    private JsonNode callSearchContent(String arguments) throws Exception {
        return callTool("search_content", arguments);
    }

    private JsonNode callTool(String name, String arguments) throws Exception {
        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored = new ProjectContextMcpServer(
                transport, new PingTool(new PingService()), listProjectsTool(),
                readFileTool(), readFileRangeTool(), batchReadTool(), batchReadRangeTool(),
                getCurrentTreeTool(), searchTool(),
                getAccessPolicyTool(), getFileMetadataTool(), searchContentTool())) {
            JettyServer httpServer = new JettyServer("127.0.0.1", 0, transport.handler());

            try {
                httpServer.start();

                URI endpoint = endpoint(httpServer);

                try (HttpClient client = HttpClient.newHttpClient()) {
                    String sessionId = initializeSession(client, endpoint);
                    String requestBody = """
                            {
                              "jsonrpc": "2.0",
                              "id": 2,
                              "method": "tools/call",
                              "params": {
                                "name": "%s",
                                "arguments": %s
                              }
                            }
                            """.formatted(name, arguments);

                    HttpResponse<String> response = client.send(
                            toolRequest(endpoint, sessionId, requestBody), HttpResponse.BodyHandlers.ofString());

                    return responseResult(response);
                }
            } finally {
                httpServer.stop();
            }
        }
    }

    private static JsonNode responseResult(HttpResponse<String> response) throws IOException {
        assertEquals(200, response.statusCode());

        String data = response.body().lines()
                .filter(line -> line.startsWith("data:"))
                .map(line -> line.substring(5).stripLeading())
                .filter(line -> !line.isEmpty())
                .findFirst()
                .orElseThrow();

        return new ObjectMapper().readTree(data).required("result");
    }

    private static String initializeSession(HttpClient client, URI endpoint) throws Exception {
        HttpResponse<String> initializeResponse = client.send(
                initializeRequest(endpoint), HttpResponse.BodyHandlers.ofString());

        assertEquals(200, initializeResponse.statusCode());

        String sessionId = initializeResponse.headers()
                .firstValue("Mcp-Session-Id")
                .orElseThrow();

        HttpResponse<String> initializedResponse = client.send(
                initializedRequest(endpoint, sessionId), HttpResponse.BodyHandlers.ofString());

        assertEquals(202, initializedResponse.statusCode());

        return sessionId;
    }

    private static HttpRequest initializeRequest(URI endpoint) {
        return HttpRequest.newBuilder()
                .uri(endpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {
                          "jsonrpc": "2.0",
                          "id": 1,
                          "method": "initialize",
                          "params": {
                            "protocolVersion": "2025-11-25",
                            "capabilities": {},
                            "clientInfo": {
                              "name": "project-context-test",
                              "version": "1.0"
                            }
                          }
                        }
                        """))
                .build();
    }

    private static HttpRequest initializedRequest(URI endpoint, String sessionId) {
        return HttpRequest.newBuilder()
                .uri(endpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Mcp-Session-Id", sessionId)
                .POST(HttpRequest.BodyPublishers.ofString("""
                        {
                          "jsonrpc": "2.0",
                          "method": "notifications/initialized"
                        }
                        """))
                .build();
    }

    private static HttpRequest toolRequest(URI endpoint, String sessionId, String body) {
        return HttpRequest.newBuilder()
                .uri(endpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .header("Mcp-Session-Id", sessionId)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private static URI endpoint(JettyServer server) {
        return URI.create("http://127.0.0.1:" + server.localPort() + McpEndpoint.MCP);
    }

    private static String jsonPath(Path path) {
        return path.toString().replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String projectVersion() {
        Properties properties = new Properties();

        try (InputStream input = ProjectContextMcpServerTest.class.getResourceAsStream(VERSION_RESOURCE)) {
            if (input == null) {
                throw new IllegalStateException("Project version resource not found: " + VERSION_RESOURCE);
            }

            properties.load(input);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load project version", e);
        }

        String version = properties.getProperty(VERSION_PROPERTY);

        if (version == null || version.isBlank()) {
            throw new IllegalStateException("Project version is missing or blank");
        }

        return version;
    }
}
