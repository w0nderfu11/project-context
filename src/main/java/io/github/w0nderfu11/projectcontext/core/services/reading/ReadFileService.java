
package io.github.w0nderfu11.projectcontext.core.services.reading;

import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathResolver;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.ByteBuffer;
import java.nio.channels.Channels;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.OpenOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;
import java.util.Set;

public final class ReadFileService {

    private static final int MAX_RANGE_LINES = 300;
    private static final int MAX_RANGE_BYTES = 256 * 1024;
    private static final int MAX_FILE_BYTES = 256 * 1024;

    private static final Logger log =
            LoggerFactory.getLogger(ReadFileService.class);

    private final ProjectPathResolver pathResolver;
    private final ProjectAccessPolicy accessPolicy;

    public ReadFileService(ProjectRegistry projectRegistry) {
        this(
                projectRegistry,
                new ProjectAccessPolicy(
                        projectRegistry,
                        PolicyConfiguration.empty()
                )
        );
    }

    public ReadFileService(
            ProjectRegistry projectRegistry,
            ProjectAccessPolicy accessPolicy
    ) {
        this.pathResolver = new ProjectPathResolver(projectRegistry);
        this.accessPolicy = Objects.requireNonNull(
                accessPolicy,
                "accessPolicy must not be null"
        );
    }

    public String read(String projectName, Path filePath)
            throws IOException {

        log.debug(
                "Starting file read: projectName={}, filePath={}",
                projectName,
                filePath
        );

        Path realPath = resolveReadableFile(projectName, filePath);

        String content;

        try (InputStream input = openReadStream(realPath)) {
            byte[] bytes = input.readNBytes(MAX_FILE_BYTES + 1);

            if (bytes.length > MAX_FILE_BYTES) {
                throw new IllegalArgumentException(
                        "file exceeds maximum allowed size: "
                                + MAX_FILE_BYTES + " bytes"
                );
            }

            content = StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        }

        log.debug(
                "File read completed: projectName={}, filePath={}",
                projectName,
                realPath
        );

        return content;
    }

    public String readRange(
            String projectName,
            Path filePath,
            int startLine,
            int endLine
    ) throws IOException {

        if (startLine < 1 || endLine < startLine) {
            throw new IllegalArgumentException(
                    "invalid line range: startLine=" + startLine
                            + ", endLine=" + endLine
            );
        }

        if ((long) endLine - startLine + 1 > MAX_RANGE_LINES) {
            throw new IllegalArgumentException(
                    "line range exceeds maximum allowed lines: "
                            + MAX_RANGE_LINES
            );
        }

        log.debug(
                "Starting file range read: projectName={}, filePath={}, startLine={}, endLine={}",
                projectName,
                filePath,
                startLine,
                endLine
        );

        Path realPath = resolveReadableFile(projectName, filePath);

        StringBuilder content = new StringBuilder();

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(
                        openReadStream(realPath),
                        StandardCharsets.UTF_8.newDecoder()
                )
        )) {
            int currentLine = 1;
            int character;

            boolean previousCarriageReturn = false;
            boolean lineInitialized = false;
            boolean lineAdded = false;

            while ((character = reader.read()) != -1) {
                if (previousCarriageReturn && character == '\n') {
                    previousCarriageReturn = false;
                    continue;
                }

                previousCarriageReturn = false;

                if (currentLine > endLine) {
                    break;
                }

                boolean lineSeparator =
                        character == '\n' || character == '\r';

                if (currentLine >= startLine) {
                    if (!lineInitialized) {
                        if (lineAdded) {
                            content.append('\n');
                        }

                        lineInitialized = true;
                        lineAdded = true;
                    }

                    if (!lineSeparator) {
                        content.append((char) character);
                    }

                    if (content.length() > MAX_RANGE_BYTES) {
                        throw new IllegalArgumentException(
                                "file range exceeds maximum allowed size: "
                                        + MAX_RANGE_BYTES + " bytes"
                        );
                    }
                }

                if (lineSeparator) {
                    currentLine++;
                    lineInitialized = false;
                    previousCarriageReturn = character == '\r';
                }
            }
        }

        if (content.toString()
                .getBytes(StandardCharsets.UTF_8).length > MAX_RANGE_BYTES) {
            throw new IllegalArgumentException(
                    "file range exceeds maximum allowed size: "
                            + MAX_RANGE_BYTES + " bytes"
            );
        }

        log.debug(
                "File range read completed: projectName={}, filePath={}, startLine={}, endLine={}",
                projectName,
                realPath,
                startLine,
                endLine
        );

        return content.toString();
    }

    void validateProject(String projectName) {
        Objects.requireNonNull(
                projectName,
                "projectName must not be null"
        );

        pathResolver.getRoot(projectName);
    }

    private Path resolveReadableFile(
            String projectName,
            Path filePath
    ) throws IOException {

        Objects.requireNonNull(
                projectName,
                "projectName must not be null"
        );

        Objects.requireNonNull(
                filePath,
                "filePath must not be null"
        );

        Path realPath = pathResolver.resolve(
                projectName,
                filePath
        );

        accessPolicy.checkAccess(projectName, realPath);

        if (!Files.isRegularFile(
                realPath,
                LinkOption.NOFOLLOW_LINKS
        )) {
            throw new IllegalArgumentException(
                    "file path must point to a regular file: "
                            + realPath
            );
        }

        if (!Files.isReadable(realPath)) {
            throw new IllegalArgumentException(
                    "file is not readable: " + realPath
            );
        }

        return realPath;
    }

    private InputStream openReadStream(Path filePath)
            throws IOException {

        return Channels.newInputStream(
                Files.newByteChannel(
                        filePath,
                        Set.<OpenOption>of(
                                StandardOpenOption.READ,
                                LinkOption.NOFOLLOW_LINKS
                        )
                )
        );
    }
}
