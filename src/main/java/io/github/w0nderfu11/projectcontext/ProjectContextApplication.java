package io.github.w0nderfu11.projectcontext;

import io.github.w0nderfu11.projectcontext.application.ListProjectsService;
import io.github.w0nderfu11.projectcontext.application.PingService;
import io.github.w0nderfu11.projectcontext.application.SearchService;
import io.github.w0nderfu11.projectcontext.application.contentsearch.SearchContentService;
import io.github.w0nderfu11.projectcontext.application.metadata.GetFileMetadataService;
import io.github.w0nderfu11.projectcontext.application.reading.BatchReadService;
import io.github.w0nderfu11.projectcontext.application.reading.ReadFileService;
import io.github.w0nderfu11.projectcontext.application.tree.GetCurrentTreeService;
import io.github.w0nderfu11.projectcontext.mcp.McpHttpTransport;
import io.github.w0nderfu11.projectcontext.mcp.ProjectContextMcpServer;
import io.github.w0nderfu11.projectcontext.mcp.tools.*;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfigurationStore;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfiguration;
import io.github.w0nderfu11.projectcontext.registry.config.ProjectConfigurationStore;
import io.github.w0nderfu11.projectcontext.server.JettyServer;

import java.io.IOException;
import java.nio.file.Path;

public final class ProjectContextApplication {

    public static void main(String[] args) throws Exception {
        Path configurationDirectory = Path.of("config");

        ProjectRegistry projectRegistry = loadProjectRegistry(
                configurationDirectory.resolve("projects.json")
        );

        PolicyConfiguration configuration = loadPolicyConfiguration(
                projectRegistry,
                configurationDirectory.resolve("policy.json")
        );

        ProjectAccessPolicy accessPolicy = new ProjectAccessPolicy(
                projectRegistry,
                configuration
        );

        PingService pingService = new PingService();

        ListProjectsService listProjectsService =
                new ListProjectsService(projectRegistry);

        ReadFileService readFileService =
                new ReadFileService(
                        projectRegistry,
                        accessPolicy
                );

        BatchReadService batchReadService =
                new BatchReadService(readFileService);

        GetCurrentTreeService getCurrentTreeService =
                new GetCurrentTreeService(
                        projectRegistry,
                        accessPolicy
                );

        GetFileMetadataService getFileMetadataService =
                new GetFileMetadataService(
                        projectRegistry,
                        accessPolicy
                );

        SearchService searchService =
                new SearchService(
                        projectRegistry,
                        accessPolicy
                );

        SearchContentService searchContentService =
                new SearchContentService(
                        projectRegistry,
                        accessPolicy
                );

        PingTool pingTool = new PingTool(pingService);

        ListProjectsTool listProjectsTool =
                new ListProjectsTool(listProjectsService);

        ReadFileTool readFileTool =
                new ReadFileTool(readFileService);

        ReadFileRangeTool readFileRangeTool =
                new ReadFileRangeTool(readFileService);

        BatchReadTool batchReadTool =
                new BatchReadTool(batchReadService);

        BatchReadRangeTool batchReadRangeTool =
                new BatchReadRangeTool(batchReadService);

        GetCurrentTreeTool getCurrentTreeTool =
                new GetCurrentTreeTool(getCurrentTreeService);

        GetFileMetadataTool getFileMetadataTool =
                new GetFileMetadataTool(getFileMetadataService);

        SearchTool searchTool =
                new SearchTool(searchService);

        SearchContentTool searchContentTool =
                new SearchContentTool(searchContentService);

        GetAccessPolicyTool getAccessPolicyTool =
                new GetAccessPolicyTool(configuration);

        McpHttpTransport transport = new McpHttpTransport();

        try (ProjectContextMcpServer ignored =
                     new ProjectContextMcpServer(
                             transport,
                             pingTool,
                             listProjectsTool,
                             readFileTool,
                             readFileRangeTool,
                             batchReadTool,
                             batchReadRangeTool,
                             getCurrentTreeTool,
                             searchTool,
                             getAccessPolicyTool,
                             getFileMetadataTool,
                             searchContentTool
                     )) {

            JettyServer server = new JettyServer(
                    "127.0.0.1",
                    8765,
                    transport.handler()
            );

            server.start();
            server.join();
        }
    }

    static ProjectRegistry loadProjectRegistry(
            Path configurationPath
    ) throws IOException {

        ProjectConfigurationStore store =
                new ProjectConfigurationStore(configurationPath);

        ProjectConfiguration configuration = store.load();

        return new ProjectRegistry(
                configuration.toProjectPaths()
        );
    }

    static PolicyConfiguration loadPolicyConfiguration(
            ProjectRegistry projectRegistry,
            Path configurationPath
    ) throws IOException {

        PolicyConfigurationStore store =
                new PolicyConfigurationStore(
                        projectRegistry,
                        configurationPath
                );

        return store.load();
    }
}