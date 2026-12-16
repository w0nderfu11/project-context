package io.github.w0nderfu11.projectcontext.core.services.search.files;

import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.CanonicalPaths;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathResolver;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.services.limits.JsonSize;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingBudget;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimitReason;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimits;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult;
import java.io.IOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.SequencedSet;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SearchFileService {
    private static final Logger log = LoggerFactory.getLogger(SearchFileService.class);

    private final ProjectPathResolver pathResolver;
    private final ProjectAccessPolicy accessPolicy;
    private final ListingLimits limits;
    private final LongSupplier nanoTime;

    public SearchFileService(ProjectRegistry projectRegistry) {
        this(projectRegistry, new ProjectAccessPolicy(projectRegistry, PolicyConfiguration.empty()));
    }

    public SearchFileService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy) {
        this(projectRegistry, accessPolicy, ListingLimits.DEFAULT);
    }

    public SearchFileService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, ListingLimits limits) {
        this(projectRegistry, accessPolicy, limits, System::nanoTime);
    }

    SearchFileService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, ListingLimits limits,
            LongSupplier nanoTime) {
        this.limits = Objects.requireNonNull(limits, "limits must not be null");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime must not be null");
        this.pathResolver = new ProjectPathResolver(projectRegistry);
        this.accessPolicy = Objects.requireNonNull(accessPolicy, "accessPolicy must not be null");
    }

    public ListingLimits limits() {
        return limits;
    }

    public ListingResult<List<String>> search(
            String projectName, String fileName, String extension, Path directoryPath) throws IOException {
        ListingBudget budget = new ListingBudget(limits, nanoTime, "paths");

        Objects.requireNonNull(projectName, "projectName must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        Objects.requireNonNull(extension, "extension must not be null");

        if (fileName.isBlank()) {
            throw new IllegalArgumentException("fileName must not be blank");
        }

        if (extension.isBlank()) {
            throw new IllegalArgumentException("extension must not be blank");
        }

        log.debug("Starting file search: projectName={}, fileName={}, extension={}, directoryPath={}", projectName,
                fileName, extension, directoryPath);

        Path requestedDirectory = directoryPath != null ? directoryPath : pathResolver.getRoot(projectName);
        Path searchPath = pathResolver.resolve(projectName, requestedDirectory);

        accessPolicy.checkAccess(projectName, searchPath);

        if (!Files.isDirectory(searchPath, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("directory path must point to a directory: " + searchPath);
        }

        String normalizedFileName = fileName.toLowerCase(Locale.ROOT);
        String normalizedExtension = extension.toLowerCase(Locale.ROOT);
        SequencedSet<String> matches = new LinkedHashSet<>();
        Deque<Path> pendingDirectories = new ArrayDeque<>();
        pendingDirectories.push(searchPath);

        while (!pendingDirectories.isEmpty() && budget.active()) {
            Path directory = pendingDirectories.pop();

            try {
                Path realDirectory = pathResolver.resolve(projectName, directory);

                if (!Files.isDirectory(realDirectory, LinkOption.NOFOLLOW_LINKS)) {
                    if (CanonicalPaths.same(directory, searchPath)) {
                        throw new IllegalArgumentException(
                                "directory path must point to a directory: " + realDirectory);
                    }

                    budget.recordInaccessibleDirectory();
                    continue;
                }

                try (DirectoryStream<Path> entries = Files.newDirectoryStream(realDirectory)) {
                    Iterator<Path> iterator = entries.iterator();

                    while (budget.active() && iterator.hasNext() && budget.visit()) {
                        Path entry = iterator.next();

                        try {
                            Path realPath = pathResolver.resolve(projectName, entry);

                            if (accessPolicy.isExcluded(projectName, realPath)) {
                                continue;
                            }

                            BasicFileAttributes attributes = CanonicalPaths.readSafeAttributes(realPath);

                            if (attributes.isDirectory()) {
                                pendingDirectories.push(realPath);
                                continue;
                            }

                            if (!attributes.isRegularFile()) {
                                continue;
                            }

                            String name = realPath.getFileName()
                                    .toString()
                                    .toLowerCase(Locale.ROOT);

                            if (!name.endsWith("." + normalizedExtension)) {
                                continue;
                            }

                            String nameWithoutExtension = name.substring(
                                    0, name.length() - normalizedExtension.length() - 1);

                            if (!nameWithoutExtension.contains(normalizedFileName)) {
                                continue;
                            }

                            String path = realPath.toString();

                            if (!matches.contains(path)) {
                                if (!budget.add(JsonSize.measure(path))) {
                                    break;
                                }

                                matches.add(path);
                            }
                        } catch (IOException | SecurityException exception) {
                            if (!(exception instanceof ProjectPathViolationException)
                                    && !accessPolicy.isExcludedFromDiagnostics(projectName, entry)) {
                                budget.recordUnclassifiedEntry();
                            }

                            log.debug("Skipping unsafe or inaccessible entry during search: filePath={}", entry,
                                    exception);
                        }
                    }
                }
            } catch (DirectoryIteratorException exception) {
                if (CanonicalPaths.same(directory, searchPath)) {
                    throw exception.getCause();
                }

                budget.recordInaccessibleDirectory();
                log.debug("Skipping directory after iteration failure: directoryPath={}", directory, exception);
            } catch (IOException | SecurityException exception) {
                if (CanonicalPaths.same(directory, searchPath)) {
                    throw exception;
                }

                if (!(exception instanceof ProjectPathViolationException)) {
                    budget.recordInaccessibleDirectory();
                }

                log.debug("Skipping unsafe or inaccessible directory during search: directoryPath={}", directory,
                        exception);
            }
        }

        List<ListingLimitReason> reasons = budget.finish(matches::removeLast);
        List<String> result = matches.stream().sorted().toList();

        log.debug("File search completed: projectName={}, matches={}", projectName, result.size());

        return new ListingResult<>(result, reasons, budget.skipped());
    }
}
