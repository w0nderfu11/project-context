package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult;
import io.github.w0nderfu11.projectcontext.core.services.search.files.SearchFileService;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SearchTool {
    private static final Logger log = LoggerFactory.getLogger(SearchTool.class);

    private static final String TOOL_NAME = "search";
    private static final String TOOL_TITLE = "Search";
    private static final String TOOL_DESCRIPTION =
            "Searches for files by name and extension in a registered Project Context project";

    private static final String PROJECT_NAME_ARGUMENT = "projectName";
    private static final String FILE_NAME_ARGUMENT = "fileName";
    private static final String EXTENSION_ARGUMENT = "extension";
    private static final String DIRECTORY_PATH_ARGUMENT = "directoryPath";

    private static final Map<String, Object> INPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    PROJECT_NAME_ARGUMENT, Map.of("type", "string", "description", "Name of the registered project"),
                    FILE_NAME_ARGUMENT, Map.of("type", "string", "description", "Full or partial file name"),
                    EXTENSION_ARGUMENT, Map.of("type", "string", "description", "Exact file extension without the dot"),
                    DIRECTORY_PATH_ARGUMENT, Map.of(
                            "type", "string",
                            "description", "Optional full path to a directory that limits the search scope")),
            "required", List.of(PROJECT_NAME_ARGUMENT, FILE_NAME_ARGUMENT, EXTENSION_ARGUMENT),
            "additionalProperties", false);

    private final SearchFileService searchFileService;

    public SearchTool(SearchFileService searchFileService) {
        this.searchFileService = Objects.requireNonNull(searchFileService, "searchFileService must not be null");
    }

    public McpServerFeatures.SyncToolSpecification specification() {
        Map<String, Object> outputSchema = ListingResponse.schema(
                "paths",
                Map.of(
                        "type", "array",
                        "maxItems", searchFileService.limits().results(),
                        "items", Map.of("type", "string")));

        McpSchema.Tool tool = McpSchema.Tool.builder(TOOL_NAME, INPUT_SCHEMA)
                .title(TOOL_TITLE)
                .description(TOOL_DESCRIPTION + ListingResponse.description(searchFileService.limits()))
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
                        String fileName = argument(request, FILE_NAME_ARGUMENT);
                        String extension = argument(request, EXTENSION_ARGUMENT);
                        String directoryPath = optionalArgument(request);

                        ListingResult<List<String>> result = searchFileService.search(projectName, fileName,
                                extension, directoryPath == null ? null : Path.of(directoryPath));

                        Map<String, Object> output = ListingResponse.output("paths", result.items(), result);

                        return McpSchema.CallToolResult.builder()
                                .content(List.of(
                                        McpSchema.TextContent.builder(
                                                McpJsonDefaults.getMapper().writeValueAsString(output)).build()))
                                .structuredContent(output)
                                .isError(false)
                                .build();
                    } catch (IllegalArgumentException | IOException | SecurityException exception) {
                        log.debug("File search failed", exception);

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

    private static String optionalArgument(McpSchema.CallToolRequest request) {
        Object value = request.arguments().get(DIRECTORY_PATH_ARGUMENT);

        if (value == null) {
            return null;
        }

        if (!(value instanceof String stringValue) || stringValue.isBlank()) {
            throw new IllegalArgumentException("argument must be a non-blank string: " + DIRECTORY_PATH_ARGUMENT);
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

        return "Unable to search the requested directory";
    }
}
