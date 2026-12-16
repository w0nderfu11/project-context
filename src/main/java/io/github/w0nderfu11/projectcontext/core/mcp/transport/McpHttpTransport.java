package io.github.w0nderfu11.projectcontext.core.mcp.transport;

import io.modelcontextprotocol.server.transport.HttpServletStreamableServerTransportProvider;
import io.modelcontextprotocol.server.transport.ServerTransportSecurityException;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import org.eclipse.jetty.ee10.servlet.ServletContextHandler;
import org.eclipse.jetty.server.Handler;

public final class McpHttpTransport {
    private final HttpServletStreamableServerTransportProvider transport;
    private final ServletContextHandler handler;

    public McpHttpTransport() {
        this.transport = HttpServletStreamableServerTransportProvider.builder()
                .mcpEndpoint(McpEndpoint.MCP)
                .securityValidator(McpHttpTransport::validateHeaders)
                .build();

        this.handler = new ServletContextHandler();
        this.handler.setContextPath("/");
        this.handler.addServlet(transport, McpEndpoint.MCP);
    }

    public HttpServletStreamableServerTransportProvider transport() {
        return transport;
    }

    public Handler handler() {
        return handler;
    }

    private static void validateHeaders(Map<String, List<String>> headers) throws ServerTransportSecurityException {
        for (String name : headers.keySet()) {
            if ("Origin".equalsIgnoreCase(name)) {
                throw new ServerTransportSecurityException(HttpServletResponse.SC_FORBIDDEN, "Invalid Origin header");
            }
        }
    }
}
