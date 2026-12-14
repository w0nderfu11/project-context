package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.core.services.search.content.SearchContentService;
import io.github.w0nderfu11.projectcontext.core.mcp.tools.SearchContentTool;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SuppressWarnings("UnnecessaryUnicodeEscape")
class SearchContentToolTest {

    @TempDir
    Path tempDir;

    @Test
    void shouldExposeContentSearchSpecification() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.Tool specification = tool.specification().tool();

        assertEquals("search_content", specification.name());
        assertEquals("Search Content", specification.title());
        assertEquals(
                "Searches text file contents recursively in a registered Project Context project "
                        + "using literal or regular expression matching, with optional surrounding "
                        + "line context and bounded results.",
                specification.description()
        );
    }

    @Test
    void shouldExposeToolAnnotations() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.ToolAnnotations annotations =
                tool.specification().tool().annotations();

        assertTrue(annotations.readOnlyHint());
        assertFalse(annotations.destructiveHint());
        assertFalse(annotations.openWorldHint());
        assertTrue(annotations.idempotentHint());
    }

    @Test
    void shouldExposePublicVisibility() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.Tool specification = tool.specification().tool();

        assertEquals("public", specification.meta().get("openai/visibility"));
    }

    @Test
    void shouldDeclareRequiredArguments() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.Tool specification = tool.specification().tool();
        JsonNode schema = McpJsonDefaults.getMapper().convertValue(
                specification.inputSchema(),
                JsonNode.class
        );
        JsonNode properties = schema.required("properties");

        assertEquals(7, properties.size());
        assertEquals(
                List.of(
                        "projectName",
                        "query",
                        "extensions"
                ),
                specification.inputSchema().get("required")
        );
        assertFalse(schema.required("additionalProperties").booleanValue());
        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validateSchema(specification.inputSchema())
                        .valid()
        );
    }

    @Test
    void shouldDeclareOptionalDefaultsAndArgumentConstraints() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.Tool specification = tool.specification().tool();
        JsonNode schema = McpJsonDefaults.getMapper().convertValue(
                specification.inputSchema(),
                JsonNode.class
        );
        JsonNode properties = schema.required("properties");

        assertEquals(
                1024,
                properties.required("query")
                        .required("maxLength")
                        .intValue()
        );
        assertEquals(
                1,
                properties.required("extensions")
                        .required("minItems")
                        .intValue()
        );
        assertEquals(
                "string",
                properties.at("/extensions/items/type").textValue()
        );
        assertEquals("string", properties.at("/directoryPath/type").textValue());
        assertEquals("LITERAL", properties.at("/matchMode/default").textValue());
        assertEquals(
                jsonArray("LITERAL", "REGEX"),
                properties.at("/matchMode/enum")
        );
        assertEquals("boolean", properties.at("/caseSensitive/type").textValue());
        assertFalse(properties.at("/caseSensitive/default").booleanValue());
        assertEquals("integer", properties.at("/contextLines/type").textValue());
        assertEquals(0, properties.at("/contextLines/minimum").intValue());
        assertEquals(5, properties.at("/contextLines/maximum").intValue());
        assertEquals(0, properties.at("/contextLines/default").intValue());
    }

    @Test
    void shouldDeclareClosedNestedResultObjectsAndBounds() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.Tool specification = tool.specification().tool();
        JsonNode schema = McpJsonDefaults.getMapper().convertValue(
                specification.outputSchema(),
                JsonNode.class
        );
        JsonNode file = schema.at("/properties/files/items");
        JsonNode match = file.at("/properties/matches/items");
        JsonNode context = match.at("/properties/contextBefore/items");
        JsonNode summary = schema.at("/properties/summary");
        JsonNode skipped = summary.at("/properties/skipped");

        assertObjectSchema(schema, List.of("files", "summary"));
        assertObjectSchema(file, List.of("filePath", "truncated", "matches"));
        assertObjectSchema(
                match,
                List.of("lineNumber", "lineContent", "contextBefore", "contextAfter")
        );
        assertObjectSchema(context, List.of("lineNumber", "lineContent"));
        assertEquals(context, match.at("/properties/contextAfter/items"));
        assertObjectSchema(
                summary,
                List.of(
                        "filesScanned",
                        "filesMatched",
                        "totalMatches",
                        "truncated",
                        "limitReasons",
                        "skipped"
                )
        );
        assertObjectSchema(
                skipped,
                List.of(
                        "unreadableFiles",
                        "invalidEncodingFiles",
                        "oversizedLines",
                        "inaccessibleDirectories"
                )
        );
        assertEquals(1, match.at("/properties/lineNumber/minimum").intValue());
        assertEquals(1, context.at("/properties/lineNumber/minimum").intValue());
        assertEquals("boolean", file.at("/properties/truncated/type").textValue());
        assertEquals(
                "boolean",
                summary.at("/properties/truncated/type").textValue()
        );
        assertEquals(
                jsonArray(
                        "FILE_MATCH_LIMIT",
                        "TOTAL_MATCH_LIMIT",
                        "TIME_LIMIT",
                        "RESPONSE_SIZE_LIMIT"
                ),
                summary.at("/properties/limitReasons/items/enum")
        );
        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validateSchema(specification.outputSchema())
                        .valid()
        );
    }

    @Test
    void shouldAcceptIntegralContextFromJsonRpcRequests() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpJsonMapper mapper = McpJsonDefaults.getMapper();

        for (String token : List.of("0", "5", "1.0", "50e-1")) {
            McpSchema.CallToolRequest request = contextRequest(mapper, token);

            McpSchema.CallToolResult result = tool.specification()
                    .callHandler()
                    .apply(null, request);

            assertFalse(result.isError(), token);
        }
    }

    @Test
    void shouldRejectInvalidContextFromJsonRpcRequests() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpJsonMapper mapper = McpJsonDefaults.getMapper();

        for (String token : List.of("1.5", "2147483648", "-2147483649", "1e-100", "15e-1")) {
            McpSchema.CallToolRequest request = contextRequest(mapper, token);
            McpSchema.CallToolResult result = tool.specification()
                    .callHandler()
                    .apply(null, request);

            assertError(result, "contextLines must be an integer between 0 and 5");
        }
    }

    @Test
    void shouldIdentifyPrecisionLostBeforeTheAdapterReceivesContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpJsonMapper mapper = McpJsonDefaults.getMapper();

        for (String token : List.of("1.00000000000000001", "5.00000000000000001", "1e-400")) {
            McpSchema.CallToolRequest request = contextRequest(mapper, token);
            Double rounded = Double.valueOf(token);

            assertEquals(rounded, request.arguments().get("contextLines"));
            assertEquals(
                    contextRequest(mapper, rounded.toString()).arguments(),
                    request.arguments()
            );
            McpSchema.CallToolResult result = tool.specification()
                    .callHandler()
                    .apply(null, request);

            assertFalse(result.isError(), token);
        }
    }

    @Test
    void shouldRejectExactFractionsWhenTheRequestMapperPreservesPrecision() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpJsonMapper mapper = new JacksonMcpJsonMapper(
                new ObjectMapper().enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
        );

        for (String token : List.of("1.00000000000000001", "5.00000000000000001", "1e-400")) {
            McpSchema.CallToolRequest request = contextRequest(mapper, token);

            assertEquals(new BigDecimal(token), request.arguments().get("contextLines"));
            assertError(
                    tool.specification().callHandler().apply(null, request),
                    "contextLines must be an integer between 0 and 5"
            );
        }
    }

    @Test
    void shouldRejectNullService() {
        NullPointerException exception = assertThrows(
                NullPointerException.class,
                () -> new SearchContentTool(null)
        );

        assertEquals(
                "searchContentService must not be null",
                exception.getMessage()
        );
    }

    @Test
    void shouldRejectMissingArgumentsMap() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        McpSchema.CallToolResult result = call(tool, null);

        assertError(result, "Search arguments are required");
    }

    @Test
    void shouldRejectMissingProjectName() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.remove("projectName");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "projectName must be a non-blank string");
    }

    @Test
    void shouldRejectNullProjectName() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("projectName", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "projectName must be a non-blank string");
    }

    @Test
    void shouldRejectMissingQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.remove("query");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectNullQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectMissingExtensions() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.remove("extensions");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectNullExtensions() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectNullDirectoryPath() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectNullCaseSensitive() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("caseSensitive", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "caseSensitive must be a boolean");
    }

    @Test
    void shouldRejectNullContextLines() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectNullMatchMode() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("matchMode", null);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "matchMode must be LITERAL or REGEX");
    }

    @Test
    void shouldRejectBlankProjectName() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("projectName", " \t");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "projectName must be a non-blank string");
    }

    @Test
    void shouldRejectBlankQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "\n");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectNumericProjectName() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("projectName", 4);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "projectName must be a non-blank string");
    }

    @Test
    void shouldRejectBooleanQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", true);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectOversizedQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "X".repeat(1025));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectOversizedSupplementaryQuery() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "\uD801\uDC00".repeat(513));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "query must be a non-blank string of at most 1024 UTF-16 code units"
        );
    }

    @Test
    void shouldRejectScalarExtensions() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", "txt");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectEmptyExtensions() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of());

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectNonStringExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("txt", 42));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectNullExtensionElement() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", Arrays.asList("txt", null));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectBlankExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of(" "));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectLeadingDotInExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of(".txt"));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectWildcardExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("t*t"));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectPaddedExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("txt "));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectPathSeparatorInExtension() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("src/txt"));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "extensions must contain valid file extensions");
    }

    @Test
    void shouldRejectUnknownMatchMode() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("matchMode", "private-mode");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "matchMode must be LITERAL or REGEX");
    }

    @Test
    void shouldRejectLowercaseMatchMode() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("matchMode", "regex");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "matchMode must be LITERAL or REGEX");
    }

    @Test
    void shouldRejectNonStringMatchMode() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("matchMode", 5);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "matchMode must be LITERAL or REGEX");
    }

    @Test
    void shouldRejectStringBoolean() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("caseSensitive", "false");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "caseSensitive must be a boolean");
    }

    @Test
    void shouldRejectStringContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", "1");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectNegativeContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", -1);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectExcessContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", 6);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectFractionalContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", new BigDecimal("1.00000000000000001"));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectOverflowingContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", new BigInteger("4294967297"));

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectNonFiniteContext() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", Double.NaN);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "contextLines must be an integer between 0 and 5");
    }

    @Test
    void shouldRejectNonStringDirectory() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", 42);

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectBlankDirectory() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", " ");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectInvalidPathSyntax() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", "private\0path");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Invalid directory path");
    }

    @Test
    void shouldRejectUnknownArgument() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("private-key", "private-value");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Unknown search argument");
    }

    @Test
    void shouldRejectUnknownProject() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("projectName", "private-project");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Invalid project or content search arguments");
    }

    @Test
    void shouldRejectRelativePath() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", "private-directory");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectInvalidRegex() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "[private-query");
        arguments.put("matchMode", "REGEX");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Invalid or unsupported regular expression");
    }

    @Test
    void shouldRejectUnsupportedLookaround() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "(?=private-query)");
        arguments.put("matchMode", "REGEX");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Invalid or unsupported regular expression");
    }

    @Test
    void shouldRejectUnsupportedBackreference() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("query", "(private-query)\\1");
        arguments.put("matchMode", "REGEX");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Invalid or unsupported regular expression");
    }

    @Test
    void shouldRejectTraversalSegments() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path directory = project.resolve("private/../hidden");
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", directory.toString());
        arguments.put("query", "private-query");

        McpSchema.CallToolResult result = call(tool(project), arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectPathOutsideRoot() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path directory = project.getParent();
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", directory.toString());
        arguments.put("query", "private-query");

        McpSchema.CallToolResult result = call(tool(project), arguments);

        assertError(result, "Access to the requested search scope is denied");
    }

    @Test
    void shouldRejectMissingSearchDirectory() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path directory = project.resolve("private-missing");
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", directory.toString());
        arguments.put("query", "private-query");

        McpSchema.CallToolResult result = call(tool(project), arguments);

        assertError(result, "Unable to read the requested search directory");
    }

    @Test
    void shouldRejectRegularFileAsDirectory() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path directory = Files.writeString(project.resolve("private.txt"), "private content");
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", directory.toString());
        arguments.put("query", "private-query");

        McpSchema.CallToolResult result = call(tool(project), arguments);

        assertError(
                result,
                "directoryPath must identify an absolute project directory"
        );
    }

    @Test
    void shouldRejectDeniedDirectoryWithoutDisclosingRuleOrPath() throws IOException {
        Path project = tempDir.toRealPath();
        Path directory = Files.createDirectory(project.resolve("private-rule"));
        PolicyRules rules = new PolicyRules(
                List.of(),
                List.of(),
                List.of(),
                List.of("private-rule")
        );
        SearchContentTool tool = tool(project, new PolicyConfiguration(rules, Map.of()));
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", directory.toString());
        arguments.put("query", "private-query");

        McpSchema.CallToolResult result = call(tool, arguments);

        assertError(result, "Access to the requested search scope is denied");
    }

    @Test
    void shouldRejectSymbolicLinkAsSearchDirectory() throws IOException {
        Path project = Files.createDirectory(tempDir.toRealPath().resolve("project"));
        Path link = project.resolve("private-link");

        try {
            Files.createSymbolicLink(link, project.getParent());
        } catch (UnsupportedOperationException | IOException | SecurityException e) {
            assumeTrue(false, "Symbolic links are not available");
        }

        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", link.toString());

        assertError(
                call(tool(project), arguments),
                "Access to the requested search scope is denied"
        );
    }

    @Test
    void shouldOmitFilesExcludedByGlobalFileNameRule() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("private.txt"), "X private");
        Path visible = Files.writeString(project.resolve("visible.txt"), "X");
        PolicyRules rules = new PolicyRules(
                List.of("private.txt"),
                List.of(),
                List.of(),
                List.of()
        );
        SearchContentTool tool = tool(
                project,
                new PolicyConfiguration(rules, Map.of())
        );

        McpSchema.CallToolResult result = call(tool, arguments());
        JsonNode body = structured(result);

        assertEquals(1, body.at("/summary/filesScanned").intValue());
        assertEquals(1, body.at("/files").size());
        assertEquals(visible.toString(), body.at("/files/0/filePath").textValue());
        assertFalse(body.at("/summary/truncated").booleanValue());
        assertFalse(body.toString().contains("private.txt"));
        assertFalse(body.toString().contains("X private"));
    }

    @Test
    void shouldOmitFilesExcludedByProjectFilePathRule() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("private.txt"), "X private");
        Path visible = Files.writeString(project.resolve("visible.txt"), "X");
        PolicyRules rules = new PolicyRules(
                List.of(),
                List.of(),
                List.of("private.txt"),
                List.of()
        );
        SearchContentTool tool = tool(
                project,
                new PolicyConfiguration(PolicyRules.empty(), Map.of("project", rules))
        );

        McpSchema.CallToolResult result = call(tool, arguments());
        JsonNode body = structured(result);

        assertEquals(1, body.at("/summary/filesScanned").intValue());
        assertEquals(1, body.at("/files").size());
        assertEquals(visible.toString(), body.at("/files/0/filePath").textValue());
        assertFalse(body.at("/summary/truncated").booleanValue());
        assertFalse(body.toString().contains("private.txt"));
        assertFalse(body.toString().contains("X private"));
    }

    @Test
    void shouldUseLiteralCaseInsensitiveRootDefaults() throws IOException {
        Path project = tempDir.toRealPath();
        Path nested = Files.createDirectory(project.resolve("nested"));
        Path file = Files.writeString(nested.resolve("a.TXT"), "  A.+  \nabc\nA12");
        Map<String, Object> arguments = arguments();
        arguments.put("query", "a.+");

        McpSchema.CallToolResult result = call(tool(project), arguments);
        JsonNode body = structured(result);

        assertEquals(file.toString(), body.at("/files/0/filePath").textValue());
        assertEquals(1, body.at("/summary/totalMatches").intValue());
        assertEquals(1, body.at("/files/0/matches/0/lineNumber").intValue());
        assertEquals(
                "  A.+  ",
                body.at("/files/0/matches/0/lineContent").textValue()
        );
        assertEquals(
                jsonArray(),
                body.at("/files/0/matches/0/contextBefore")
        );
        assertEquals(
                jsonArray(),
                body.at("/files/0/matches/0/contextAfter")
        );
        assertEquals(
                "Files scanned: 1, files matched: 1, matches: 1, status: complete",
                ((McpSchema.TextContent) result.content().getFirst()).text()
        );
    }

    @Test
    void shouldFindRegexMatches() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("a.txt"), "X12\nX\nX34");
        Map<String, Object> arguments = arguments();
        arguments.put("query", "X[0-9]+");
        arguments.put("matchMode", "REGEX");

        JsonNode body = structured(call(tool(project), arguments));

        assertEquals(2, body.at("/summary/totalMatches").intValue());
        assertEquals(3, body.at("/files/0/matches/1/lineNumber").intValue());
    }

    @Test
    void shouldHonorCaseSensitivity() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("a.txt"), "x\nX");
        Map<String, Object> arguments = arguments();
        arguments.put("caseSensitive", true);

        JsonNode body = structured(call(tool(project), arguments));

        assertEquals(1, body.at("/summary/totalMatches").intValue());
        assertEquals(2, body.at("/files/0/matches/0/lineNumber").intValue());
    }

    @Test
    void shouldSearchMultipleExtensionsInDirectoryOrder() throws IOException {
        Path project = tempDir.toRealPath();
        Path last = Files.writeString(project.resolve("z.TXT"), "X");
        Path first = Files.writeString(project.resolve("a.Java"), "X");
        Files.writeString(project.resolve("skip.log"), "X");
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("txt", "java"));

        JsonNode body = structured(call(tool(project), arguments));

        assertEquals(2, body.at("/summary/filesScanned").intValue());
        assertEquals(2, body.at("/summary/filesMatched").intValue());
        assertEquals(first.toString(), body.at("/files/0/filePath").textValue());
        assertEquals(last.toString(), body.at("/files/1/filePath").textValue());
    }

    @Test
    void shouldLimitSearchToRequestedDirectory() throws IOException {
        Path project = tempDir.toRealPath();
        Path nested = Files.createDirectory(project.resolve("nested"));
        Path file = Files.writeString(nested.resolve("a.txt"), "X");
        Files.writeString(project.resolve("outside.txt"), "X");
        Map<String, Object> arguments = arguments();
        arguments.put("directoryPath", nested.toString());

        JsonNode body = structured(call(tool(project), arguments));

        assertEquals(1, body.at("/summary/filesScanned").intValue());
        assertEquals(file.toString(), body.at("/files/0/filePath").textValue());
    }

    @Test
    void shouldReturnCompleteEmptyResult() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("a.txt"), "no match");

        JsonNode body = structured(call(tool(project), arguments()));

        assertEquals(
                jsonArray(),
                body.required("files")
        );
        assertEquals(1, body.at("/summary/filesScanned").intValue());
        assertEquals(0, body.at("/summary/filesMatched").intValue());
        assertEquals(0, body.at("/summary/totalMatches").intValue());
        assertFalse(body.at("/summary/truncated").booleanValue());
        assertEquals(
                jsonArray(),
                body.at("/summary/limitReasons")
        );
    }

    @Test
    void shouldSerializeNumberedContextAndOriginalText() throws IOException {
        Path project = tempDir.toRealPath();
        String line = " X\t\"\\\u0001\uD83D\uDE00\u6F22 ";
        Files.writeString(project.resolve("a.txt"), "first\r\n" + line + "\r\nlast");
        SearchContentTool tool = tool(project);
        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", new BigDecimal("1.0"));

        McpSchema.CallToolResult result = call(tool, arguments);
        JsonNode body = structured(result);
        JsonNode match = body.at("/files/0/matches/0");

        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validate(
                                tool.specification().tool().outputSchema(),
                                body
                        )
                        .valid()
        );
        assertEquals(2, match.required("lineNumber").intValue());
        assertEquals(line, match.required("lineContent").textValue());
        assertEquals(1, match.at("/contextBefore/0/lineNumber").intValue());
        assertEquals(
                "first",
                match.at("/contextBefore/0/lineContent").textValue()
        );
        assertEquals(3, match.at("/contextAfter/0/lineNumber").intValue());
        assertEquals("last", match.at("/contextAfter/0/lineContent").textValue());
    }

    @Test
    void shouldReturnPartialSuccessAtFileMatchLimit() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("a.txt"), "X\n".repeat(31));
        Files.writeString(project.resolve("b.txt"), "X");

        McpSchema.CallToolResult result = call(tool(project), arguments());
        JsonNode body = structured(result);

        assertEquals(31, body.at("/summary/totalMatches").intValue());
        assertTrue(body.at("/summary/truncated").booleanValue());
        assertTrue(body.at("/files/0/truncated").booleanValue());
        assertFalse(body.at("/files/1/truncated").booleanValue());
        assertEquals(30, body.at("/files/0/matches").size());
        assertEquals(
                jsonArray("FILE_MATCH_LIMIT"),
                body.at("/summary/limitReasons")
        );
        assertEquals(
                "Files scanned: 2, files matched: 2, matches: 31, status: partial",
                ((McpSchema.TextContent) result.content().getFirst()).text()
        );
    }

    @Test
    void shouldReturnPartialSuccessAtTotalMatchLimit() throws IOException {
        Path project = tempDir.toRealPath();
        for (int index = 0; index < 5; index++) {
            Files.writeString(project.resolve(index + ".txt"), "X\n".repeat(25));
        }

        JsonNode body = structured(call(tool(project), arguments()));

        assertEquals(100, body.at("/summary/totalMatches").intValue());
        assertEquals(4, body.at("/summary/filesScanned").intValue());
        assertTrue(body.at("/summary/truncated").booleanValue());
        assertTrue(body.at("/files/3/truncated").booleanValue());
        assertEquals(
                jsonArray("TOTAL_MATCH_LIMIT"),
                body.at("/summary/limitReasons")
        );
    }

    @Test
    void shouldKeepEscapedStructuredContentWithinResponseSizeLimit() throws IOException {
        Path project = tempDir.toRealPath();
        String line = "X\t\"\\\u0001\uD83D\uDE00\u6F22".repeat(600);

        for (int index = 0; index < 4; index++) {
            Files.writeString(
                    project.resolve("\u6F22" + index + ".txt"),
                    (line + "\n").repeat(30)
            );
        }

        Map<String, Object> arguments = arguments();
        arguments.put("contextLines", 5);
        SearchContentTool tool = tool(project);

        McpSchema.CallToolResult result = call(tool, arguments);
        JsonNode body = structured(result);
        byte[] bytes = McpJsonDefaults.getMapper()
                .writeValueAsBytes(result.structuredContent());

        assertTrue(bytes.length > 100_000);
        assertTrue(bytes.length <= 262_144);
        assertEquals(
                jsonArray("RESPONSE_SIZE_LIMIT"),
                body.at("/summary/limitReasons")
        );
        assertTrue(body.at("/summary/truncated").booleanValue());
        assertTrue(body.at("/files/0/truncated").booleanValue());
        assertEquals(
                line,
                body.at("/files/0/matches/0/contextAfter/0/lineContent").textValue()
        );
        assertEquals(
                body,
                McpJsonDefaults.getMapper().readValue(bytes, JsonNode.class)
        );
        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validate(
                                tool.specification().tool().outputSchema(),
                                body
                        )
                        .valid()
        );
        McpSchema.TextContent summary = (McpSchema.TextContent) result.content().getFirst();
        assertTrue(summary.text().length() < 100);
    }

    @Test
    void shouldReturnPartialSuccessForOversizedLines() throws IOException {
        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("a.txt"), "X".repeat(5001) + "\nX");

        JsonNode body = structured(call(tool(project), arguments()));

        assertTrue(body.at("/summary/truncated").booleanValue());
        assertTrue(body.at("/files/0/truncated").booleanValue());
        assertEquals(1, body.at("/summary/skipped/oversizedLines").intValue());
        assertEquals(2, body.at("/files/0/matches/0/lineNumber").intValue());
        assertEquals(1, body.at("/summary/totalMatches").intValue());
        assertEquals(
                jsonArray(),
                body.at("/summary/limitReasons")
        );
    }

    @Test
    void shouldReturnPartialSuccessForInvalidUtf8() throws IOException {
        Path project = tempDir.toRealPath();
        Files.write(project.resolve("bad.txt"), new byte[]{(byte) 0xC3, 0x28});
        Files.writeString(project.resolve("good.txt"), "X");

        JsonNode body = structured(call(tool(project), arguments()));

        assertTrue(body.at("/summary/truncated").booleanValue());
        assertEquals(
                1,
                body.at("/summary/skipped/invalidEncodingFiles").intValue()
        );
        assertEquals(2, body.at("/summary/filesScanned").intValue());
        assertEquals(1, body.at("/summary/filesMatched").intValue());
        assertEquals(1, body.at("/summary/totalMatches").intValue());
        assertEquals(
                jsonArray(),
                body.at("/summary/limitReasons")
        );
    }

    @Test
    void shouldAcceptACompoundExtensionWithInternalSpaceInTheSchemaAndSearch()
            throws IOException {

        Path project = tempDir.toRealPath();
        Files.writeString(project.resolve("archive.A B.gz"), "X");
        SearchContentTool tool = tool(project);
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("a b.gz"));

        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validate(
                                tool.specification().tool().inputSchema(),
                                arguments
                        )
                        .valid()
        );
        JsonNode body = structured(call(tool, arguments));

        assertEquals(1, body.at("/summary/totalMatches").intValue());
    }

    @Test
    void shouldRejectTrailingUnicodeWhitespaceInTheSchemaAndSearch() throws IOException {
        SearchContentTool tool = tool(tempDir.toRealPath());
        Map<String, Object> arguments = arguments();
        arguments.put("extensions", List.of("txt\u2003"));

        assertFalse(
                McpJsonDefaults.getSchemaValidator()
                        .validate(
                                tool.specification().tool().inputSchema(),
                                arguments
                        )
                        .valid()
        );
        assertError(
                call(tool, arguments),
                "extensions must contain valid file extensions"
        );
    }

    private SearchContentTool tool(Path project) throws IOException {
        return tool(project, PolicyConfiguration.empty());
    }

    private SearchContentTool tool(
            Path project,
            PolicyConfiguration configuration
    ) throws IOException {
        ProjectRegistry registry = new ProjectRegistry(
                Map.of("project", project)
        );
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(
                registry,
                configuration
        );
        SearchContentService service = new SearchContentService(
                registry,
                accessPolicy
        );

        return new SearchContentTool(service);
    }

    private static Map<String, Object> arguments() {
        return new HashMap<>(Map.of(
                "projectName", "project",
                "query", "X",
                "extensions", List.of("txt")
        ));
    }

    private static McpSchema.CallToolResult call(
            SearchContentTool tool,
            Map<String, Object> arguments
    ) {
        McpSchema.CallToolRequest request =
                McpSchema.CallToolRequest.builder("search_content")
                        .arguments(arguments)
                        .build();

        return tool.specification()
                .callHandler()
                .apply(null, request);
    }

    private static McpSchema.CallToolRequest contextRequest(
            McpJsonMapper mapper,
            String number
    ) throws IOException {
        String json = """
                {
                  "jsonrpc": "2.0",
                  "id": 1,
                  "method": "tools/call",
                  "params": {
                    "name": "search_content",
                    "arguments": {
                      "projectName": "project",
                      "query": "X",
                      "extensions": ["txt"],
                      "contextLines": %s
                    }
                  }
                }
                """.formatted(number);
        McpSchema.JSONRPCRequest request =
                (McpSchema.JSONRPCRequest) McpSchema.deserializeJsonRpcMessage(mapper, json);

        return mapper.convertValue(request.params(), McpSchema.CallToolRequest.class);
    }

    private static JsonNode structured(McpSchema.CallToolResult result) throws IOException {
        assertFalse(result.isError());
        assertEquals(1, result.content().size());

        byte[] response = McpJsonDefaults.getMapper().writeValueAsBytes(result);
        return McpJsonDefaults.getMapper()
                .readValue(response, JsonNode.class)
                .required("structuredContent");
    }

    private static JsonNode jsonArray(String... values) {
        return McpJsonDefaults.getMapper().convertValue(values, JsonNode.class);
    }

    private static void assertObjectSchema(
            JsonNode schema,
            List<String> required
    ) {
        assertEquals("object", schema.required("type").textValue());
        assertFalse(schema.required("additionalProperties").booleanValue());
        assertEquals(required.size(), schema.required("properties").size());
        assertEquals(
                McpJsonDefaults.getMapper().convertValue(required, JsonNode.class),
                schema.required("required")
        );
    }

    private static void assertError(
            McpSchema.CallToolResult result,
            String expectedMessage
    ) {
        assertTrue(result.isError());
        assertNull(result.structuredContent());
        assertEquals(1, result.content().size());
        assertEquals(
                expectedMessage,
                ((McpSchema.TextContent) result.content().getFirst()).text()
        );
    }
}
