package io.github.w0nderfu11.projectcontext.core.server;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class McpTestClient {

    private McpTestClient() {
    }

    static JsonNode callTool(
            int port,
            String toolName
    ) throws Exception {

        return callTool(
                port,
                toolName,
                Map.of()
        );
    }

    static JsonNode callTool(
            int port,
            String toolName,
            Map<String, Object> arguments
    ) throws Exception {

        JsonNode result = callToolResult(
                port,
                toolName,
                arguments
        );

        assertFalse(
                result.required("isError").booleanValue(),
                result::toPrettyString
        );

        return result.required("structuredContent");
    }

    static JsonNode callToolResult(
            int port,
            String toolName,
            Map<String, Object> arguments
    ) throws Exception {

        URI endpoint = URI.create(
                "http://127.0.0.1:" + port + "/mcp"
        );

        ObjectMapper mapper = new ObjectMapper();

        try (HttpClient client = HttpClient.newHttpClient()) {
            String sessionId = initializeSession(client, endpoint);

            HttpResponse<String> response = client.send(
                    request(
                            endpoint,
                            sessionId,
                            """
                            {
                              "jsonrpc": "2.0",
                              "id": 2,
                              "method": "tools/call",
                              "params": {
                                "name": "%s",
                                "arguments": %s
                              }
                            }
                            """.formatted(
                                    toolName,
                                    mapper.writeValueAsString(arguments)
                            )
                    ),
                    HttpResponse.BodyHandlers.ofString()
            );

            assertEquals(200, response.statusCode());

            String data = response.body().lines()
                    .filter(line -> line.startsWith("data:"))
                    .map(line -> line.substring(5).stripLeading())
                    .filter(line -> !line.isEmpty())
                    .findFirst()
                    .orElseThrow();

            return mapper.readTree(data).required("result");
        }
    }

    static String initializeSession(
            HttpClient client,
            URI endpoint
    ) throws Exception {
        HttpResponse<String> initializeResponse = client.send(
                request(
                        endpoint,
                        null,
                        """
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
                        """
                ),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(
                200,
                initializeResponse.statusCode()
        );

        String sessionId = initializeResponse.headers()
                .firstValue("Mcp-Session-Id")
                .orElseThrow();

        HttpResponse<String> initializedResponse = client.send(
                request(
                        endpoint,
                        sessionId,
                        """
                        {
                          "jsonrpc": "2.0",
                          "method": "notifications/initialized"
                        }
                        """
                ),
                HttpResponse.BodyHandlers.ofString()
        );

        assertEquals(
                202,
                initializedResponse.statusCode()
        );

        return sessionId;
    }

    private static HttpRequest request(
            URI endpoint,
            String sessionId,
            String body
    ) {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(endpoint)
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .header(
                        "Accept",
                        "application/json, text/event-stream"
                );

        if (sessionId != null) {
            builder.header("Mcp-Session-Id", sessionId);
        }

        return builder
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }
}
