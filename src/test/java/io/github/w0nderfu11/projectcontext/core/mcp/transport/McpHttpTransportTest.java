package io.github.w0nderfu11.projectcontext.core.mcp.transport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.w0nderfu11.projectcontext.core.server.JettyServer;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import org.junit.jupiter.api.Test;

class McpHttpTransportTest {
    @Test
    void shouldCreateTransport() {
        McpHttpTransport mcpTransport = new McpHttpTransport();

        assertNotNull(mcpTransport.transport());
        assertNotNull(mcpTransport.handler());
    }

    @Test
    void shouldExposeHandlerThatCanRunWithJetty() throws Exception {
        McpHttpTransport mcpTransport = new McpHttpTransport();
        JettyServer server = new JettyServer("127.0.0.1", 0, mcpTransport.handler());

        try {
            server.start();

            assertTrue(server.isRunning());
            assertTrue(server.localPort() > 0);
        } finally {
            server.stop();
        }
    }

    @Test
    void shouldRejectPostWithAnyOrigin() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();
        JettyServer server = new JettyServer("127.0.0.1", 0, transport.handler());

        try (HttpClient client = HttpClient.newHttpClient()) {
            server.start();

            URI endpoint = endpoint(server);

            for (String origin : List.of(
                    "https://example.com",
                    "http://127.0.0.1:" + server.localPort(),
                    "",
                    "null")) {
                assertForbidden(client, postRequest(endpoint).header("Origin", origin).build());
            }

            assertForbidden(client, postRequest(endpoint)
                            .header("oRiGiN", "https://example.com")
                            .build());

            assertForbidden(client, postRequest(endpoint)
                            .header("Origin", "https://example.com")
                            .header("Origin", "https://example.org")
                            .build());
        } finally {
            server.stop();
        }
    }

    @Test
    void shouldRejectGetAndDeleteWithOriginBeforeSessionValidation() throws Exception {
        McpHttpTransport transport = new McpHttpTransport();
        JettyServer server = new JettyServer("127.0.0.1", 0, transport.handler());

        try (HttpClient client = HttpClient.newHttpClient()) {
            server.start();

            URI endpoint = endpoint(server);

            assertForbidden(client, HttpRequest.newBuilder(endpoint)
                            .header("Origin", "https://example.com")
                            .GET()
                            .build());

            assertForbidden(client, HttpRequest.newBuilder(endpoint)
                            .header("Origin", "https://example.com")
                            .DELETE()
                            .build());
        } finally {
            server.stop();
        }
    }

    private static URI endpoint(JettyServer server) {
        return URI.create("http://127.0.0.1:" + server.localPort() + McpEndpoint.MCP);
    }

    private static HttpRequest.Builder postRequest(URI endpoint) {
        return HttpRequest.newBuilder(endpoint)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("{}"));
    }

    private static void assertForbidden(HttpClient client, HttpRequest request) throws Exception {
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

        assertEquals(403, response.statusCode());
        assertTrue(response.headers().firstValue("Mcp-Session-Id").isEmpty());

        if (!"DELETE".equals(request.method())) {
            assertTrue(response.body().contains("Invalid Origin header"));
        }
    }
}
