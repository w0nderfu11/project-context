
package io.github.w0nderfu11.projectcontext.core.mcp;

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
import io.github.w0nderfu11.projectcontext.core.mcp.transport.McpHttpTransport;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpSyncServer;

import java.io.IOException;
import java.util.Objects;
import java.util.Properties;

public final class ProjectContextMcpServer implements AutoCloseable {

    private static final String SERVER_NAME = "project-context";
    private static final String VERSION_RESOURCE = "/project-context.properties";
    private static final String VERSION_PROPERTY = "project.version";

    private final McpSyncServer server;

    public ProjectContextMcpServer(
            McpHttpTransport transport,
            PingTool pingTool,
            ListProjectsTool listProjectsTool,
            ReadFileTool readFileTool,
            ReadFileRangeTool readFileRangeTool,
            BatchReadTool batchReadTool,
            BatchReadRangeTool batchReadRangeTool,
            GetCurrentTreeTool getCurrentTreeTool,
            SearchTool searchTool,
            GetAccessPolicyTool getAccessPolicyTool,
            GetFileMetadataTool getFileMetadataTool,
            SearchContentTool searchContentTool
    ) {
        Objects.requireNonNull(transport, "transport must not be null");
        Objects.requireNonNull(pingTool, "pingTool must not be null");
        Objects.requireNonNull(
                listProjectsTool,
                "listProjectsTool must not be null"
        );
        Objects.requireNonNull(
                readFileTool,
                "readFileTool must not be null"
        );
        Objects.requireNonNull(
                readFileRangeTool,
                "readFileRangeTool must not be null"
        );
        Objects.requireNonNull(
                batchReadTool,
                "batchReadTool must not be null"
        );
        Objects.requireNonNull(
                batchReadRangeTool,
                "batchReadRangeTool must not be null"
        );
        Objects.requireNonNull(
                getCurrentTreeTool,
                "getCurrentTreeTool must not be null"
        );
        Objects.requireNonNull(
                searchTool,
                "searchTool must not be null"
        );
        Objects.requireNonNull(
                getAccessPolicyTool,
                "getAccessPolicyTool must not be null"
        );

        Objects.requireNonNull(
                getFileMetadataTool,
                "getFileMetadataTool must not be null"
        );

        Objects.requireNonNull(
                searchContentTool,
                "searchContentTool must not be null"
        );

        this.server = McpServer.sync(transport.transport())
                .serverInfo(SERVER_NAME, projectVersion())
                .tools(
                        pingTool.specification(),
                        listProjectsTool.specification(),
                        readFileTool.specification(),
                        readFileRangeTool.specification(),
                        batchReadTool.specification(),
                        batchReadRangeTool.specification(),
                        getCurrentTreeTool.specification(),
                        searchTool.specification(),
                        getAccessPolicyTool.specification(),
                        getFileMetadataTool.specification(),
                        searchContentTool.specification()
                )
                .build();
    }

    @Override
    public void close() {
        server.closeGracefully();
    }

    private static String projectVersion() {
        Properties properties = new Properties();

        try (var input = ProjectContextMcpServer.class
                .getResourceAsStream(VERSION_RESOURCE)) {

            if (input == null) {
                throw new IllegalStateException(
                        "Project version resource not found: " + VERSION_RESOURCE
                );
            }

            properties.load(input);
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Failed to load project version",
                    e
            );
        }

        String version = properties.getProperty(VERSION_PROPERTY);

        if (version == null || version.isBlank()) {
            throw new IllegalStateException(
                    "Project version is missing or blank"
            );
        }

        return version;
    }
}
