package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.services.reading.ReadFileService;
import io.github.w0nderfu11.projectcontext.core.services.reading.ReadLimits;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class ReadFileTool {
    private static final Logger log = LoggerFactory.getLogger(ReadFileTool.class);

    private static final String TOOL_NAME = "read_file";
    private static final String TOOL_TITLE = "Read File";

    private static final String PROJECT_NAME_ARGUMENT = "projectName";
    private static final String FILE_PATH_ARGUMENT = "filePath";

    private static final Map<String, Object> INPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    PROJECT_NAME_ARGUMENT, Map.of("type", "string", "description", "Name of the registered project"),
                    FILE_PATH_ARGUMENT, Map.of("type", "string", "description", "Full path to the file")),
            "required", List.of(PROJECT_NAME_ARGUMENT, FILE_PATH_ARGUMENT),
            "additionalProperties", false);

    private static final Map<String, Object> OUTPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of("content", Map.of("type", "string")),
            "required", List.of("content"),
            "additionalProperties", false);

    private final ReadFileService readFileService;

    public ReadFileTool(ReadFileService readFileService) {
        this.readFileService = Objects.requireNonNull(readFileService, "readFileService must not be null");
    }

    public McpServerFeatures.SyncToolSpecification specification() {
        ReadLimits limits = readFileService.limits();
        McpSchema.Tool tool = McpSchema.Tool.builder(TOOL_NAME, INPUT_SCHEMA)
                .title(TOOL_TITLE)
                .description("Reads a text file from a registered Project Context project"
                        + " (maximum " + limits.fileBytes() + " bytes per file" + ")")
                .outputSchema(OUTPUT_SCHEMA)
                .annotations(
                        McpSchema.ToolAnnotations.builder()
                                .readOnlyHint(true)
                                .destructiveHint(false)
                                .openWorldHint(false)
                                .idempotentHint(true)
                                .build())
                .meta(Map.of("openai/visibility", "public"))
                .build();

        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> {
                    try {
                        String projectName = argument(request, PROJECT_NAME_ARGUMENT);
                        String filePath = argument(request, FILE_PATH_ARGUMENT);
                        String content = readFileService.read(projectName, Path.of(filePath));

                        return McpSchema.CallToolResult.builder()
                                .content(List.of(McpSchema.TextContent.builder(content).build()))
                                .structuredContent(Map.of("content", content))
                                .isError(false)
                                .build();
                    } catch (IllegalArgumentException | IOException exception) {
                        log.debug("File read failed", exception);

                        return McpSchema.CallToolResult.builder()
                                .content(List.of(McpSchema.TextContent.builder(safeErrorMessage(exception)).build()))
                                .isError(true)
                                .build();
                    }
                })
                .build();
    }

    private static String argument(McpSchema.CallToolRequest request, String name) {
        Object value = request.arguments() == null ? null : request.arguments().get(name);

        if (!(value instanceof String stringValue) || stringValue.isBlank()) {
            throw new IllegalArgumentException("argument must be a non-blank string: " + name);
        }

        return stringValue;
    }

    private static String safeErrorMessage(Exception exception) {
        if (exception instanceof ProjectAccessDeniedException || exception instanceof ProjectPathViolationException) {
            return exception.getMessage();
        }

        if (exception instanceof IllegalArgumentException) {
            String message = exception.getMessage();

            if (message != null
                    && (message.startsWith("argument must be a non-blank string: ")
                            || message.equals("requestedPath must be absolute")
                            || message.equals("requestedPath must not contain '..' segments")
                            || message.matches("project is not registered: [\\p{L}\\p{N}_. -]+")
                            || message.matches("file exceeds maximum allowed size: [0-9]+ bytes"))) {
                return message;
            }

            if (message != null && message.startsWith("project is not registered:")) {
                return "project is not registered";
            }
        }

        return "Unable to read the requested file";
    }
}
