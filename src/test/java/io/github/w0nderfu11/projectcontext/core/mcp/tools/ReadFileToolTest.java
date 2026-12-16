package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyRules;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.services.reading.ReadFileService;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReadFileToolTest {
    @TempDir
    Path tempDir;

    @Test
    void shouldCreateReadFileToolSpecification() throws IOException {
        ReadFileTool readFileTool = tool();
        McpServerFeatures.SyncToolSpecification specification = readFileTool.specification();

        assertEquals("read_file", specification.tool().name());
        assertEquals("Read File", specification.tool().title());
        assertEquals(
                "Reads a text file from a registered Project Context project (maximum 262144 bytes per file)",
                specification.tool().description());
    }

    @Test
    void shouldExposeToolAnnotations() throws IOException {
        ReadFileTool readFileTool = tool();
        McpSchema.ToolAnnotations annotations = readFileTool.specification().tool().annotations();

        assertTrue(annotations.readOnlyHint());
        assertFalse(annotations.destructiveHint());
        assertFalse(annotations.openWorldHint());
        assertTrue(annotations.idempotentHint());
    }

    @Test
    void shouldExposeInputSchema() throws IOException {
        ReadFileTool readFileTool = tool();
        Map<String, Object> inputSchema = readFileTool.specification().tool().inputSchema();

        assertEquals("object", inputSchema.get("type"));
        assertEquals(List.of("projectName", "filePath"), inputSchema.get("required"));
        assertEquals(false, inputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposeOutputSchema() throws IOException {
        ReadFileTool readFileTool = tool();
        Map<String, Object> outputSchema = readFileTool.specification().tool().outputSchema();

        assertEquals("object", outputSchema.get("type"));
        assertEquals(Map.of("content", Map.of("type", "string")), outputSchema.get("properties"));
        assertEquals(List.of("content"), outputSchema.get("required"));
        assertEquals(false, outputSchema.get("additionalProperties"));
    }

    @Test
    void shouldExposePublicVisibility() throws IOException {
        ReadFileTool readFileTool = tool();
        Map<String, Object> meta = readFileTool.specification().tool().meta();

        assertEquals("public", meta.get("openai/visibility"));
    }

    @Test
    void shouldRejectNullReadFileService() {
        NullPointerException exception = assertThrows(NullPointerException.class, () -> new ReadFileTool(null));

        assertEquals("readFileService must not be null", exception.getMessage());
    }

    @Test
    void shouldReturnFileContent() throws IOException {
        Path file = Files.writeString(tempDir.toRealPath().resolve("Example.java"), "public class Example {}");
        ReadFileTool readFileTool = tool();

        McpSchema.CallToolResult result = call(
                readFileTool, Map.of("projectName", "project", "filePath", file.toString()));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("public class Example {}", content.text());
        assertEquals(Map.of("content", "public class Example {}"), result.structuredContent());
        assertFalse(result.isError());
    }

    @Test
    void shouldReturnErrorForBlankFilePath() throws IOException {
        ReadFileTool readFileTool = tool();
        McpSchema.CallToolResult result = call(readFileTool, Map.of("projectName", "project", "filePath", " "));
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("argument must be a non-blank string: filePath", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldReturnErrorForUnregisteredProject() throws IOException {
        Path file = Files.createFile(tempDir.toRealPath().resolve("Example.java"));
        ReadFileTool readFileTool = tool();

        McpSchema.CallToolResult result = call(
                readFileTool, Map.of("projectName", "unknown", "filePath", file.toString()));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertEquals("project is not registered: unknown", content.text());
        assertTrue(result.isError());
    }

    @Test
    void shouldNotEchoPathAsUnregisteredProjectName() throws IOException {
        Path file = tempDir.toRealPath().resolve("Example.java");

        McpSchema.CallToolResult result = call(
                tool(), Map.of("projectName", tempDir.toRealPath().toString(), "filePath", file.toString()));

        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertTrue(result.isError());
        assertEquals("project is not registered", content.text());
    }

    @Test
    void shouldPreserveFileSizeLimitMessage() throws IOException {
        Path file = Files.write(tempDir.toRealPath().resolve("large.txt"), new byte[256 * 1024 + 1]);

        assertError(tool(), file, "file exceeds maximum allowed size: 262144 bytes");
    }

    @Test
    void shouldHidePathForMissingFile() throws IOException {
        Path missing = tempDir.toRealPath().resolve("missing.txt");

        assertError(tool(), missing, "Unable to read the requested file");
    }

    @Test
    void shouldHidePathWhenProjectRootIsDeleted() throws IOException {
        Path root = Files.createDirectory(tempDir.toRealPath().resolve("project-root"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", root));
        ReadFileTool tool = new ReadFileTool(new ReadFileService(registry));

        Files.delete(root);

        assertError(tool, root.resolve("Example.java"), "Unable to read the requested file");
    }

    @Test
    void shouldRejectPathOutsideProjectRoot() throws IOException {
        assertError(tool(), tempDir.toRealPath().getParent(), "Path is outside the registered project root");
    }

    @Test
    void shouldHidePathForDirectory() throws IOException {
        assertError(tool(), tempDir.toRealPath(), "Unable to read the requested file");
    }

    @Test
    void shouldHideDecodingErrorForInvalidUtf8() throws IOException {
        Path file = Files.write(tempDir.toRealPath().resolve("invalid.txt"), new byte[] {(byte) 0xC3, 0x28});

        assertError(tool(), file, "Unable to read the requested file");
    }

    @Test
    void shouldReturnAccessDeniedMessage() throws IOException {
        Path file = Files.createFile(tempDir.toRealPath().resolve("blocked.txt"));
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));
        PolicyRules rules = new PolicyRules(List.of(), List.of(), List.of("blocked.txt"), List.of());
        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(registry, new PolicyConfiguration(rules, Map.of()));
        ReadFileTool tool = new ReadFileTool(new ReadFileService(registry, accessPolicy));

        assertError(tool, file, "Access denied by GLOBAL FILE_PATH rule: blocked.txt");
    }

    private ReadFileTool tool() throws IOException {
        ProjectRegistry registry = new ProjectRegistry(Map.of("project", tempDir));

        return new ReadFileTool(new ReadFileService(registry));
    }

    private static McpSchema.CallToolResult call(ReadFileTool readFileTool, Map<String, Object> arguments) {
        McpSchema.CallToolRequest request = McpSchema.CallToolRequest.builder("read_file")
                .arguments(arguments)
                .build();

        return readFileTool.specification().callHandler().apply(null, request);
    }

    private static void assertError(ReadFileTool tool, Path filePath, String expectedMessage) {
        McpSchema.CallToolResult result = call(tool, Map.of("projectName", "project", "filePath", filePath.toString()));
        McpSchema.TextContent content = (McpSchema.TextContent) result.content().getFirst();

        assertTrue(result.isError());
        assertEquals(expectedMessage, content.text());
    }
}
