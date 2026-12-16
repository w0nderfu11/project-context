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
import io.github.w0nderfu11.projectcontext.core.services.tree.GetCurrentTreeService;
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

class GetCurrentTreeToolTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldCreateGetCurrentTreeToolSpecification() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();
        McpServerFeatures.SyncToolSpecification specification = getCurrentTreeTool.specification();

        assertEquals("get_current_tree", specification.tool().name());
        assertEquals("Get Current Tree", specification.tool().title());
        assertEquals(
                "Lists files and directories one level below a directory in a registered Project Context project"
                        + ". Returns up to 1000 results, visits up to 100000 entries and allows "
                        + "262144 structured bytes within 30000 ms. "
                        + "Check truncated and limitReasons for resource limits and skipped for filesystem errors.",
                specification.tool().description());
    }

    @Test
    void shouldExposeToolAnnotations() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();
        McpSchema.ToolAnnotations annotations = getCurrentTreeTool.specification().tool().annotations();

        assertTrue(annotations.readOnlyHint());
        assertFalse(annotations.destructiveHint());
        assertFalse(annotations.openWorldHint());
        assertTrue(annotations.idempotentHint());
    }

    @Test
    void shouldExposeInputSchema() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();
        Map<String, Object> inputSchema = getCurrentTreeTool.specification().tool().inputSchema();

        assertEquals("object", inputSchema.get("type"));
        assertEquals(List.of("projectName", "directoryPath"), inputSchema.get("required"));
        assertEquals(false, inputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposeOutputSchema() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();
        Map<String, Object> outputSchema = getCurrentTreeTool.specification().tool().outputSchema();

        assertEquals("object", outputSchema.get("type"));
        assertEquals(List.of("entries", "truncated", "limitReasons", "skipped"), outputSchema.get("required"));
        assertEquals(false, outputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposePublicVisibility() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();
        Map<String, Object> meta = getCurrentTreeTool.specification().tool().meta();

        assertEquals("public", meta.get("openai/visibility"));
    }

    @Test
    void shouldRejectNullGetCurrentTreeService() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> new GetCurrentTreeTool(null));

        assertEquals("getCurrentTreeService must not be null", exception.getMessage());
    }

    @Test
    @SuppressWarnings("unchecked")
    void shouldReturnDirectoryEntries() throws IOException {
        Path directory = Files.createDirectory(tempDir.toRealPath().resolve("src"));
        Path nestedDirectory = Files.createDirectory(directory.resolve("main"));
        Path file = Files.createFile(directory.resolve("Example.java"));
        GetCurrentTreeTool getCurrentTreeTool = tool();

        McpSchema.CallToolResult result = call(
                getCurrentTreeTool, Map.of("projectName", "project", "directoryPath", directory.toString()));

        Map<String, Object> structuredContent = (Map<String, Object>) result.structuredContent();
        Map<String, String> entries = (Map<String, String>) structuredContent.get("entries");

        assertEquals(2, entries.size());
        assertEquals("DIRECTORY", entries.get(nestedDirectory.toString()));
        assertEquals("FILE", entries.get(file.toString()));
        assertFalse(result.isError());
    }

    @Test
    void shouldReturnErrorForBlankDirectoryPath() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();

        McpSchema.CallToolResult result = call(
                getCurrentTreeTool, Map.of("projectName", "project", "directoryPath", " "));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("argument must be a non-blank string: directoryPath", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldReturnErrorForUnregisteredProject() throws IOException {
        GetCurrentTreeTool getCurrentTreeTool = tool();

        McpSchema.CallToolResult result = call(
                getCurrentTreeTool, Map.of("projectName", "unknown", "directoryPath", tempDir.toRealPath().toString()));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("project is not registered: unknown", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldHidePathForMissingDirectory() throws IOException {
        Path missing = tempDir.toRealPath().resolve("missing");

        assertError(tool(), missing, "Unable to list the requested directory");
    }

    @Test
    void shouldHidePathWhenProjectRootIsDeleted() throws IOException {
        Path root = Files.createDirectory(tempDir.toRealPath().resolve("project-root"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        GetCurrentTreeTool tool = new GetCurrentTreeTool(new GetCurrentTreeService(registry));

        Files.delete(root);

        assertError(tool, root, "Unable to list the requested directory");
    }

    @Test
    void shouldRejectPathOutsideProjectRoot() throws IOException {
        assertError(tool(), tempDir.toRealPath().getParent(), "Path is outside the registered project root");
    }

    @Test
    void shouldHidePathForRegularFile() throws IOException {
        Path file = Files.createFile(tempDir.toRealPath().resolve("Example.java"));

        assertError(tool(), file, "Unable to list the requested directory");
    }

    @Test
    void shouldReturnAccessDeniedMessage() throws IOException {
        Path directory = Files.createDirectory(tempDir.toRealPath().resolve("blocked"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        PolicyRules rules = new PolicyRules(List.of(), List.of(), List.of(), List.of("blocked"));
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, new PolicyConfiguration(rules, Map.of()));
        GetCurrentTreeTool tool = new GetCurrentTreeTool(new GetCurrentTreeService(registry, accessPolicy));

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
        GetCurrentTreeTool tool = new GetCurrentTreeTool(new GetCurrentTreeService(registry, policy, limits));

        McpSchema.CallToolResult result = call(
                tool, Map.of("projectName", "project", "directoryPath", root.toString()));

        ObjectMapper mapper = new ObjectMapper();
        JsonNode output = mapper.valueToTree(result.structuredContent());
        JsonNode schema = mapper.valueToTree(tool.specification().tool().outputSchema());

        assertFalse(result.isError());
        assertTrue(
                McpJsonDefaults.getSchemaValidator()
                        .validate(tool.specification().tool().outputSchema(), output)
                        .valid());
        assertTrue(output.required("truncated").booleanValue());
        assertEquals(1, output.required("entries").size());
        assertEquals("RESULT_LIMIT", output.at("/limitReasons/0").textValue());
        assertEquals(1, schema.at("/properties/entries/maxProperties").intValue());
        assertTrue(tool.specification().tool().description().contains("1024 structured bytes"));
    }

    private GetCurrentTreeTool tool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));

        return new GetCurrentTreeTool(new GetCurrentTreeService(registry));
    }

    private static McpSchema.CallToolResult call(GetCurrentTreeTool getCurrentTreeTool, Map<String, Object> arguments) {
        McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder("get_current_tree")
                .arguments(arguments)
                .build();

        return getCurrentTreeTool.specification().callHandler().apply(null, request);
    }

    private static void assertError(GetCurrentTreeTool tool, Path directoryPath, String expectedMessage) {
        McpSchema.CallToolResult result = call(
                tool, Map.of("projectName", "project", "directoryPath", directoryPath.toString()));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertTrue(result.isError());
        assertEquals(expectedMessage, content.text());
    }
}
