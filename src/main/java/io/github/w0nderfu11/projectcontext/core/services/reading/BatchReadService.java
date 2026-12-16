package io.github.w0nderfu11.projectcontext.core.services.reading;

import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BatchReadService {
    private static final Logger log = LoggerFactory.getLogger(BatchReadService.class);

    private final ReadFileService readFileService;

    public BatchReadService(ReadFileService readFileService) {
        this.readFileService = Objects.requireNonNull(readFileService, "readFileService must not be null");
    }

    public ReadLimits limits() {
        return readFileService.limits();
    }

    public List<BatchReadResult<Path>> read(String projectName, List<Path> filePaths) {
        validateRequest(projectName, filePaths, Path::toString);

        log.debug("Starting batch file read: projectName={}, files={}", projectName, filePaths.size());

        List<BatchReadResult<Path>> results = new ArrayList<>();

        for (Path filePath : filePaths) {
            try {
                String content = readFileService.read(projectName, filePath);

                results.add(BatchReadResult.success(filePath, content));
            } catch (IOException | IllegalArgumentException exception) {
                log.debug("Batch file read failed: projectName={}, filePath={}", projectName, filePath, exception);

                results.add(BatchReadResult.failure(filePath, safeErrorMessage(exception)));
            }
        }

        log.debug("Batch file read completed: projectName={}, files={}", projectName, results.size());

        return results;
    }

    public List<BatchReadResult<FileRangeRequest>> readRanges(String projectName, List<FileRangeRequest> requests) {
        validateRequest(projectName, requests, RangeKey::new);

        log.debug("Starting batch range read: projectName={}, ranges={}", projectName, requests.size());

        List<BatchReadResult<FileRangeRequest>> results = new ArrayList<>();

        for (FileRangeRequest request : requests) {
            try {
                String content = readFileService.readRange(
                        projectName, request.filePath(), request.startLine(), request.endLine());

                results.add(BatchReadResult.success(request, content));
            } catch (IOException | IllegalArgumentException exception) {
                log.debug("Batch range read failed: projectName={}, request={}", projectName, request, exception);

                results.add(BatchReadResult.failure(request, safeErrorMessage(exception)));
            }
        }

        log.debug("Batch range read completed: projectName={}, ranges={}", projectName, results.size());

        return results;
    }

    private <T, K> void validateRequest(String projectName, List<T> requests, Function<T, K> requestKey) {
        Objects.requireNonNull(projectName, "projectName must not be null");
        Objects.requireNonNull(requests, "requests must not be null");

        if (requests.isEmpty() || requests.size() > limits().batchSize()) {
            throw new IllegalArgumentException("Batch size must be between 1 and " + limits().batchSize());
        }

        Set<K> uniqueRequests = new HashSet<>();

        for (T request : requests) {
            if (request == null) {
                throw new IllegalArgumentException("Batch must not contain null entries");
            }

            if (!uniqueRequests.add(requestKey.apply(request))) {
                throw new IllegalArgumentException("Batch must not contain duplicate entries");
            }
        }

        readFileService.validateProject(projectName);
    }

    private static String safeErrorMessage(Exception exception) {
        if (exception instanceof ProjectAccessDeniedException) {
            return exception.getMessage();
        }

        if (exception instanceof NoSuchFileException) {
            return "File not found";
        }

        if (exception instanceof IllegalArgumentException) {
            String message = exception.getMessage();

            if (message != null
                    && (message.startsWith("invalid line range:")
                            || message.startsWith("line range exceeds maximum")
                            || message.startsWith("file range exceeds maximum")
                            || message.startsWith("file exceeds maximum"))) {
                return message;
            }
        }

        return "Unable to read the requested file";
    }

    private record RangeKey(String filePath, int startLine, int endLine) {
        private RangeKey(FileRangeRequest request) {
            this(request.filePath().toString(), request.startLine(), request.endLine());
        }
    }
}
