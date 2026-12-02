package io.github.w0nderfu11.projectcontext.mcp.tools;

import io.github.w0nderfu11.projectcontext.application.contentsearch.SearchContentService;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.MatchMode;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.SearchLimitReason;
import io.github.w0nderfu11.projectcontext.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessDeniedException;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class SearchContentTool {

    private static final Logger log =
            LoggerFactory.getLogger(SearchContentTool.class);

    private static final String TOOL_NAME = "search_content";
    private static final String TOOL_TITLE = "Search Content";
    private static final String TOOL_DESCRIPTION =
            "Searches text file contents recursively in a registered Project Context project "
                    + "using literal or regular expression matching, with optional surrounding "
                    + "line context and bounded results.";

    private static final String PROJECT_NAME_ARGUMENT = "projectName";
    private static final String QUERY_ARGUMENT = "query";
    private static final String EXTENSIONS_ARGUMENT = "extensions";
    private static final String DIRECTORY_PATH_ARGUMENT = "directoryPath";
    private static final String MATCH_MODE_ARGUMENT = "matchMode";
    private static final String CASE_SENSITIVE_ARGUMENT = "caseSensitive";
    private static final String CONTEXT_LINES_ARGUMENT = "contextLines";

    private static final String JAVA_WHITESPACE =
            "\\u0009-\\u000d\\u001c-\\u0020\\u1680\\u2000-\\u2006"
                    + "\\u2008-\\u200a\\u2028\\u2029\\u205f\\u3000";
    private static final String NON_BLANK_PATTERN = "[^" + JAVA_WHITESPACE + "]";

    private static final Map<String, Object> INPUT_PROPERTIES = Map.of(
            PROJECT_NAME_ARGUMENT, Map.of(
                    "type", "string",
                    "minLength", 1,
                    "pattern", NON_BLANK_PATTERN,
                    "description", "Name of the registered project"
            ),
            QUERY_ARGUMENT, Map.of(
                    "type", "string",
                    "minLength", 1,
                    "maxLength", 1024,
                    "pattern", NON_BLANK_PATTERN,
                    "description", "Text to find on a physical line, up to 1024 UTF-16 code units"
            ),
            EXTENSIONS_ARGUMENT, Map.of(
                    "type", "array",
                    "minItems", 1,
                    "items", Map.of(
                            "type", "string",
                            "minLength", 1,
                            "not", Map.of(
                                    "pattern", "^[." + JAVA_WHITESPACE + "]|[" + JAVA_WHITESPACE
                                            + "](?![\\s\\S])|[*/?\\[\\]{}\\\\]"
                            )
                    ),
                    "description", "Case-insensitive extensions without a leading dot, outer "
                            + "whitespace, wildcards or path separators"
            ),
            DIRECTORY_PATH_ARGUMENT, Map.of(
                    "type", "string",
                    "minLength", 1,
                    "pattern", NON_BLANK_PATTERN,
                    "description", "Absolute directory to search recursively. "
                            + "Defaults to the registered project root."
            ),
            MATCH_MODE_ARGUMENT, Map.of(
                    "type", "string",
                    "enum", List.of("LITERAL", "REGEX"),
                    "default", "LITERAL",
                    "description", "Literal text or RE2/J syntax. "
                            + "Lookaround and backreferences are unsupported."
            ),
            CASE_SENSITIVE_ARGUMENT, Map.of(
                    "type", "boolean",
                    "default", false,
                    "description", "Match the query with case sensitivity"
            ),
            CONTEXT_LINES_ARGUMENT, Map.of(
                    "type", "integer",
                    "minimum", 0,
                    "maximum", 5,
                    "default", 0,
                    "description", "Number of surrounding physical lines on each side, "
                            + "returned with line numbers"
            )
    );

    private static final Map<String, Object> INPUT_SCHEMA = Map.of(
            "type", "object",
            "description", "Reads strict UTF-8. Skipped entries or lines can yield partial results. "
                    + "Limits are 30 matches per file, 100 overall, 30 seconds "
                    + "and 256 KiB of structured content.",
            "properties", INPUT_PROPERTIES,
            "required", List.of(
                    PROJECT_NAME_ARGUMENT,
                    QUERY_ARGUMENT,
                    EXTENSIONS_ARGUMENT
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> LINE_NUMBER_SCHEMA =
            Map.of(
                    "type", "integer",
                    "minimum", 1
            );
    private static final Map<String, Object> COUNTER_SCHEMA =
            Map.of(
                    "type", "integer",
                    "minimum", 0
            );

    private static final Map<String, Object> CONTEXT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "lineNumber", LINE_NUMBER_SCHEMA,
                    "lineContent", Map.of("type", "string")
            ),
            "required", List.of(
                    "lineNumber",
                    "lineContent"
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> MATCH_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "lineNumber", LINE_NUMBER_SCHEMA,
                    "lineContent", Map.of("type", "string"),
                    "contextBefore", Map.of(
                            "type", "array",
                            "items", CONTEXT_SCHEMA
                    ),
                    "contextAfter", Map.of(
                            "type", "array",
                            "items", CONTEXT_SCHEMA
                    )
            ),
            "required", List.of(
                    "lineNumber",
                    "lineContent",
                    "contextBefore",
                    "contextAfter"
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> FILE_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "filePath", Map.of("type", "string"),
                    "truncated", Map.of("type", "boolean"),
                    "matches", Map.of(
                            "type", "array",
                            "items", MATCH_SCHEMA
                    )
            ),
            "required", List.of(
                    "filePath",
                    "truncated",
                    "matches"
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> SKIPPED_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "unreadableFiles", COUNTER_SCHEMA,
                    "invalidEncodingFiles", COUNTER_SCHEMA,
                    "oversizedLines", COUNTER_SCHEMA,
                    "inaccessibleDirectories", COUNTER_SCHEMA
            ),
            "required", List.of(
                    "unreadableFiles",
                    "invalidEncodingFiles",
                    "oversizedLines",
                    "inaccessibleDirectories"
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> SUMMARY_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "filesScanned", COUNTER_SCHEMA,
                    "filesMatched", COUNTER_SCHEMA,
                    "totalMatches", COUNTER_SCHEMA,
                    "truncated", Map.of("type", "boolean"),
                    "limitReasons", Map.of(
                            "type", "array",
                            "items", Map.of(
                                    "type", "string",
                                    "enum", List.of(
                                            SearchLimitReason.FILE_MATCH_LIMIT.name(),
                                            SearchLimitReason.TOTAL_MATCH_LIMIT.name(),
                                            SearchLimitReason.TIME_LIMIT.name(),
                                            SearchLimitReason.RESPONSE_SIZE_LIMIT.name()
                                    )
                            )
                    ),
                    "skipped", SKIPPED_SCHEMA
            ),
            "required", List.of(
                    "filesScanned",
                    "filesMatched",
                    "totalMatches",
                    "truncated",
                    "limitReasons",
                    "skipped"
            ),
            "additionalProperties", false
    );

    private static final Map<String, Object> OUTPUT_SCHEMA = Map.of(
            "type", "object",
            "properties", Map.of(
                    "files", Map.of(
                            "type", "array",
                            "items", FILE_SCHEMA
                    ),
                    "summary", SUMMARY_SCHEMA
            ),
            "required", List.of(
                    "files",
                    "summary"
            ),
            "additionalProperties", false
    );

    private final SearchContentService searchContentService;

    public SearchContentTool(SearchContentService searchContentService) {
        this.searchContentService = Objects.requireNonNull(
                searchContentService,
                "searchContentService must not be null"
        );
    }

    public McpServerFeatures.SyncToolSpecification specification() {
        McpSchema.Tool tool = McpSchema.Tool.builder(
                        TOOL_NAME,
                        INPUT_SCHEMA
                )
                .title(TOOL_TITLE)
                .description(TOOL_DESCRIPTION)
                .outputSchema(OUTPUT_SCHEMA)
                .annotations(
                        McpSchema.ToolAnnotations.builder()
                                .readOnlyHint(true)
                                .destructiveHint(false)
                                .openWorldHint(false)
                                .idempotentHint(true)
                                .build()
                )
                .meta(Map.of(
                        "openai/visibility", "public"
                ))
                .build();

        return McpServerFeatures.SyncToolSpecification.builder()
                .tool(tool)
                .callHandler((exchange, request) -> search(request.arguments()))
                .build();
    }

    private McpSchema.CallToolResult search(Map<String, Object> arguments) {
        if (arguments == null) {
            return error("Search arguments are required");
        }

        for (String name : arguments.keySet()) {
            if (name == null || !INPUT_PROPERTIES.containsKey(name)) {
                return error("Unknown search argument");
            }
        }

        try {
            String projectName = stringArgument(
                    arguments,
                    PROJECT_NAME_ARGUMENT
            );
            String query = stringArgument(
                    arguments,
                    QUERY_ARGUMENT
            );
            List<String> extensions = extensions(
                    arguments.get(EXTENSIONS_ARGUMENT)
            );
            Path directoryPath = arguments.containsKey(DIRECTORY_PATH_ARGUMENT)
                    ? Path.of(
                            stringArgument(arguments, DIRECTORY_PATH_ARGUMENT)
                    )
                    : null;
            MatchMode matchMode = arguments.containsKey(MATCH_MODE_ARGUMENT)
                    ? matchMode(
                            stringArgument(arguments, MATCH_MODE_ARGUMENT)
                    )
                    : MatchMode.LITERAL;

            Object caseSensitive = arguments.getOrDefault(
                    CASE_SENSITIVE_ARGUMENT,
                    false
            );

            if (!(caseSensitive instanceof Boolean sensitive)) {
                return error("caseSensitive must be a boolean");
            }

            int contextLines = contextLines(
                    arguments.getOrDefault(CONTEXT_LINES_ARGUMENT, 0)
            );

            ContentSearchResult result = searchContentService.search(
                    projectName,
                    query,
                    extensions,
                    directoryPath,
                    matchMode,
                    sensitive,
                    contextLines
            );

            ContentSearchResult.Summary summary = result.summary();
            String text = "Files scanned: " + summary.filesScanned()
                    + ", files matched: " + summary.filesMatched()
                    + ", matches: " + summary.totalMatches()
                    + ", status: " + (summary.truncated() ? "partial" : "complete");

            return McpSchema.CallToolResult.builder()
                    .content(List.of(
                            McpSchema.TextContent.builder(text).build()
                    ))
                    .structuredContent(result)
                    .isError(false)
                    .build();
        } catch (InvalidPathException e) {
            return error("Invalid directory path");
        } catch (
                ProjectPathViolationException
                        | ProjectAccessDeniedException
                        | SecurityException e
        ) {
            return error("Access to the requested search scope is denied");
        } catch (IllegalArgumentException e) {
            return error(safeArgumentError(e));
        } catch (IOException e) {
            return error("Unable to read the requested search directory");
        }
    }

    private static String stringArgument(
            Map<String, Object> arguments,
            String name
    ) {
        if (!(arguments.get(name) instanceof String value)
                || value.isBlank()) {
            throw new IllegalArgumentException("Invalid " + name);
        }

        return value;
    }

    private static List<String> extensions(Object value) {
        if (!(value instanceof List<?> list)) {
            throw new IllegalArgumentException("Invalid extensions");
        }

        List<String> extensions = new ArrayList<>();

        for (Object item : list) {
            if (!(item instanceof String extension)) {
                throw new IllegalArgumentException("Invalid extensions");
            }

            extensions.add(extension);
        }

        return extensions;
    }

    private static MatchMode matchMode(String value) {
        try {
            return MatchMode.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid matchMode");
        }
    }

    private static int contextLines(Object value) {
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("Invalid contextLines");
        }

        try {
            return new BigDecimal(number.toString()).intValueExact();
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException("Invalid contextLines");
        }
    }

    private static String safeArgumentError(IllegalArgumentException exception) {
        String message = exception.getMessage();

        if (message == null) {
            return "Invalid content search arguments";
        }

        if (message.equals("Invalid projectName")) {
            return "projectName must be a non-blank string";
        }

        if (message.equals("Invalid query")
                || message.equals("query must contain 1 to 1024 characters and not be blank")) {
            return "query must be a non-blank string of at most 1024 UTF-16 code units";
        }

        if (message.equals("Invalid extensions")
                || message.equals("extensions must not be empty")
                || message.equals("Expected a file extension without a leading dot or wildcards")) {
            return "extensions must contain valid file extensions";
        }

        if (message.equals("Invalid directoryPath")
                || message.equals("requestedPath must be absolute")
                || message.equals("requestedPath must not contain '..' segments")
                || message.equals("directoryPath must point to a directory")) {
            return "directoryPath must identify an absolute project directory";
        }

        if (message.equals("Invalid contextLines")
                || message.equals("contextLines must be between 0 and 5")) {
            return "contextLines must be an integer between 0 and 5";
        }

        if (message.equals("Invalid matchMode")) {
            return "matchMode must be LITERAL or REGEX";
        }

        if (message.equals("Invalid or unsupported regular expression")) {
            return "Invalid or unsupported regular expression";
        }

        return "Invalid project or content search arguments";
    }

    private static McpSchema.CallToolResult error(String message) {
        log.debug("Content search request failed: {}", message);

        return McpSchema.CallToolResult.builder()
                .content(List.of(
                        McpSchema.TextContent.builder(message).build()
                ))
                .isError(true)
                .build();
    }
}
