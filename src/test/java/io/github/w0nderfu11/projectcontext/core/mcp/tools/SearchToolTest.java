package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimits;
import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalLimits;
import io.github.w0nderfu11.projectcontext.core.services.search.files.SearchFileService;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SearchToolTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldCreateSearchToolSpecification() throws IOException {
        SearchTool searchTool = tool();
        McpServerFeatures.SyncToolSpecification specification = searchTool.specification();

        assertEquals("search", specification.tool().name());
        assertEquals("Search", specification.tool().title());
        assertEquals(
                "Searches for files by name and extension in a registered Project Context project"
                        + ". Returns up to 1000 results, visits up to 100000 entries and allows "
                        + "262144 structured bytes within 30000 ms. "
                        + "Check truncated and limitReasons for resource limits and skipped for filesystem errors.",
                specification.tool().description());
    }

    @Test
    void shouldExposeToolAnnotations() throws IOException {
        SearchTool searchTool = tool();
        McpSchema.ToolAnnotations annotations = searchTool.specification().tool().annotations();

        assertTrue(annotations.readOnlyHint());
        assertFalse(annotations.destructiveHint());
        assertFalse(annotations.openWorldHint());
        assertTrue(annotations.idempotentHint());
    }

    @Test
    void shouldExposeInputSchema() throws IOException {
        SearchTool searchTool = tool();
        Map<String, Object> inputSchema = searchTool.specification().tool().inputSchema();

        assertEquals("object", inputSchema.get("type"));
        assertEquals(List.of("projectName", "fileName", "extension"), inputSchema.get("required"));
        assertEquals(false, inputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposeOutputSchema() throws IOException {
        SearchTool searchTool = tool();
        Map<String, Object> outputSchema = searchTool.specification().tool().outputSchema();

        assertEquals("object", outputSchema.get("type"));
        assertEquals(
                Map.of(
                        "skipped", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "inaccessibleDirectories", Map.of("type", "integer", "minimum", 0),
                                        "unclassifiedEntries", Map.of("type", "integer", "minimum", 0)),
                                "required", List.of("inaccessibleDirectories", "unclassifiedEntries"),
                                "additionalProperties", false),
                        "truncated", Map.of("type", "boolean"),
                        "limitReasons", Map.of(
                                "type", "array",
                                "items", Map.of(
                                        "type", "string",
                                        "enum", List.of("RESULT_LIMIT", "TIME_LIMIT", "RESPONSE_SIZE_LIMIT",
                                                "ENTRY_VISIT_LIMIT"))),
                        "paths",
                        Map.of("maxItems", 1000, "type", "array", "items", Map.of("type", "string"))),
                outputSchema.get("properties"));
        assertEquals(List.of("paths", "truncated", "limitReasons", "skipped"), outputSchema.get("required"));
        assertEquals(false, outputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposePublicVisibility() throws IOException {
        SearchTool searchTool = tool();
        Map<String, Object> meta = searchTool.specification().tool().meta();

        assertEquals("public", meta.get("openai/visibility"));
    }

    @Test
    void shouldRejectNullSearchFileService() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> new SearchTool(null));

        assertEquals("searchFileService must not be null", exception.getMessage());
    }

    @Test
    void shouldReturnMatchingPaths() throws IOException {
        Path file = Files.createFile(tempDir.toRealPath().resolve("ProjectContextApplication.java"));
        SearchTool searchTool = tool();

        McpSchema.CallToolResult result = call(
                searchTool, Map.of("projectName", "project", "fileName", "contextapp", "extension", "java"));

        assertEquals(
                Map.of(
                        "truncated", false,
                        "limitReasons", List.of(),
                        "skipped", Map.of("inaccessibleDirectories", 0, "unclassifiedEntries", 0),
                        "paths",
                        List.of(file.toRealPath().toString())),
                result.structuredContent());
        assertFalse(result.isError());
    }

    @Test
    void shouldLimitSearchToOptionalDirectory() throws IOException {
        Path mainDirectory = Files.createDirectories(tempDir.toRealPath().resolve("src/main"));
        Path testDirectory = Files.createDirectories(tempDir.toRealPath().resolve("src/test"));
        Path mainFile = Files.createFile(mainDirectory.resolve("Example.java"));

        Files.createFile(testDirectory.resolve("Example.java"));

        SearchTool searchTool = tool();

        McpSchema.CallToolResult result = call(
                searchTool,
                Map.of(
                        "projectName", "project",
                        "fileName", "example",
                        "extension", "java",
                        "directoryPath", mainDirectory.toString()));

        assertEquals(
                Map.of(
                        "truncated", false,
                        "limitReasons", List.of(),
                        "skipped", Map.of("inaccessibleDirectories", 0, "unclassifiedEntries", 0),
                        "paths",
                        List.of(mainFile.toRealPath().toString())),
                result.structuredContent());
        assertFalse(result.isError());
    }

    @Test
    void shouldReturnErrorForBlankFileName() throws IOException {
        SearchTool searchTool = tool();

        McpSchema.CallToolResult result = call(
                searchTool, Map.of("projectName", "project", "fileName", " ", "extension", "java"));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("argument must be a non-blank string: fileName", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldReturnErrorForBlankOptionalDirectoryPath() throws IOException {
        SearchTool searchTool = tool();

        McpSchema.CallToolResult result = call(searchTool,
                Map.of("projectName", "project", "fileName", "example", "extension", "java", "directoryPath", " "));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("argument must be a non-blank string: directoryPath", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldReturnErrorForUnregisteredProject() throws IOException {
        SearchTool searchTool = tool();

        McpSchema.CallToolResult result = call(
                searchTool, Map.of("projectName", "unknown", "fileName", "example", "extension", "java"));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("project is not registered: unknown", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldHidePathForMissingDirectory() throws IOException {
        Path missing = tempDir.toRealPath().resolve("missing");

        assertError(tool(), missing, "Unable to search the requested directory");
    }

    @Test
    void shouldHidePathWhenProjectRootIsDeleted() throws IOException {
        Path root = Files.createDirectory(tempDir.toRealPath().resolve("project-root"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        SearchTool tool = new SearchTool(new SearchFileService(registry));

        Files.delete(root);

        McpSchema.CallToolResult result = call(
                tool, Map.of("projectName", "project", "fileName", "example", "extension", "java"));

        assertError(result, "Unable to search the requested directory");
    }

    @Test
    void shouldRejectPathOutsideProjectRoot() throws IOException {
        assertError(tool(), tempDir.toRealPath().getParent(), "Path is outside the registered project root");
    }

    @Test
    void shouldHidePathForRegularFile() throws IOException {
        Path file = Files.createFile(tempDir.toRealPath().resolve("Example.java"));

        assertError(tool(), file, "Unable to search the requested directory");
    }

    @Test
    void shouldReturnAccessDeniedMessage() throws IOException {
        Path directory = Files.createDirectory(tempDir.toRealPath().resolve("blocked"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        PolicyRules rules = new PolicyRules(List.of(), List.of(), List.of(), List.of("blocked"));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, new PolicyConfiguration(rules, Map.of()));
        SearchTool tool = new SearchTool(new SearchFileService(registry, accessPolicy));

        assertError(tool, directory, "Access denied by GLOBAL DIRECTORY_PATH rule: blocked");
    }

    @Test
    void shouldExposePartialResultsWithoutToolError() throws IOException {
        Path root = tempDir.toRealPath();
        Files.createFile(root.resolve("matchA.txt"));
        Files.createFile(root.resolve("matchB.txt"));

        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        ProjectAccessPolicy policy = new ProjectAccessPolicy(registry, PolicyConfiguration.empty());
        ListingLimits limits = new ListingLimits(1, 1024, TraversalLimits.DEFAULT);
        SearchTool tool = new SearchTool(new SearchFileService(registry, policy, limits));

        McpSchema.CallToolResult result = call(
                tool, Map.of("projectName", "project", "fileName", "match", "extension", "txt"));

        ObjectMapper mapper = new ObjectMapper();
        JsonNode output = mapper.valueToTree(result.structuredContent());
        JsonNode schema = mapper.valueToTree(tool.specification().tool().outputSchema());

        assertFalse(result.isError());
        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validate(tool.specification().tool().outputSchema(), output)
                        .valid());
        assertTrue(output.required("truncated").booleanValue());
        assertEquals(1, output.required("paths").size());
        assertEquals("RESULT_LIMIT", output.at("/limitReasons/0").textValue());
        assertEquals(1, schema.at("/properties/paths/maxItems").intValue());
        assertTrue(tool.specification().tool().description().contains("1024 structured bytes"));
    }

    private SearchTool tool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));

        return new SearchTool(new SearchFileService(registry));
    }

    private static McpSchema.CallToolResult call(SearchTool searchTool, Map<String, Object> arguments) {
        McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder("search")
                .arguments(arguments)
                .build();

        return searchTool.specification().callHandler().apply(null, request);
    }

    private static void assertError(SearchTool tool, Path directoryPath, String expectedMessage) {
        McpSchema.CallToolResult result = call(
                tool,
                Map.of(
                        "projectName", "project",
                        "fileName", "example",
                        "extension", "java",
                        "directoryPath", directoryPath.toString()));

        assertError(result, expectedMessage);
    }

    private static void assertError(McpSchema.CallToolResult result, String expectedMessage) {
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertTrue(result.isError());
        assertEquals(expectedMessage, content.text());
    }
}
