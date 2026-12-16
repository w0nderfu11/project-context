package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult;
import io.github.w0nderfu11.projectcontext.core.services.tree.GetCurrentTreeService;
import io.github.w0nderfu11.projectcontext.core.services.tree.TreeEntryType;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GetCurrentTreeTool {
    private static final Logger log = LoggerFactory.getLogger(GetCurrentTreeTool.class);

    private static final String TOOL_NAME = "get_current_tree";
    private static final String TOOL_TITLE = "Get Current Tree";
    private static final String TOOL_DESCRIPTION =
            "Lists files and directories one level below a directory in a registered Project Context project";

    private static final String PROJECT_NAME_ARGUMENT = "projectName";
    private static final String DIRECTORY_PATH_ARGUMENT = "directoryPath";

    private static final Map<String, Object> INPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    PROJECT_NAME_ARGUMENT, Map.of("type", "string", "description", "Name of the registered project"),
                    DIRECTORY_PATH_ARGUMENT, Map.of("type", "string", "description", "Full path to the directory")),
            "required", List.of(PROJECT_NAME_ARGUMENT, DIRECTORY_PATH_ARGUMENT),
            "additionalProperties", false);

    private final GetCurrentTreeService getCurrentTreeService;

    public GetCurrentTreeTool(GetCurrentTreeService getCurrentTreeService) {
        this.getCurrentTreeService = Objects.requireNonNull(
                getCurrentTreeService, "getCurrentTreeService must not be null");
    }

    public McpServerFeatures.SyncToolSpecification specification() {
        Map<String, Object> outputSchema = ListingResponse.schema(
                "entries",
                Map.of(
                        "type", "object",
                        "maxProperties", getCurrentTreeService.limits().results(),
                        "additionalProperties", Map.of(
                                "type", "string",
                                "enum", List.of(TreeEntryType.FILE.name(), TreeEntryType.DIRECTORY.name()))));

        McpSchema.Tool tool = McpSchema.Tool.builder(TOOL_NAME, INPUT_SCHEMA)
                .title(TOOL_TITLE)
                .description(TOOL_DESCRIPTION + ListingResponse.description(getCurrentTreeService.limits()))
                .outputSchema(outputSchema)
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
                        String directoryPath = argument(request, DIRECTORY_PATH_ARGUMENT);

                        ListingResult<Map<String, TreeEntryType>> result =
                                getCurrentTreeService.get(projectName, Path.of(directoryPath));

                        Map<String, String> entries = new HashMap<>();

                        result.items().forEach((path, type) -> entries.put(path, type.name()));

                        Map<String, Object> output = ListingResponse.output("entries", entries, result);

                        return McpSchema.CallToolResult.builder()
                                .content(List.of(
                                        McpSchema.TextContent.builder(
                                                McpJsonDefaults.getMapper().writeValueAsString(output)).build()))
                                .structuredContent(output)
                                .isError(false)
                                .build();
                    } catch (IllegalArgumentException | IOException | SecurityException exception) {
                        log.debug("Directory listing failed", exception);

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
                            || message.matches("project is not registered: [\\p{L}\\p{N}_. -]+"))) {
                return message;
            }

            if (message != null && message.startsWith("project is not registered:")) {
                return "project is not registered";
            }
        }

        return "Unable to list the requested directory";
    }
}
