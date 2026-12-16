package io.github.w0nderfu11.projectcontext.core.services.tree;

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
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SequencedMap;
import java.util.function.LongSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class GetCurrentTreeService {
    private static final Logger log = LoggerFactory.getLogger(GetCurrentTreeService.class);

    private final ProjectPathResolver pathResolver;
    private final ProjectAccessPolicy accessPolicy;
    private final ListingLimits limits;
    private final LongSupplier nanoTime;

    public GetCurrentTreeService(ProjectRegistry projectRegistry) {
        this(projectRegistry, new ProjectAccessPolicy(projectRegistry, PolicyConfiguration.empty()));
    }

    public GetCurrentTreeService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy) {
        this(projectRegistry, accessPolicy, ListingLimits.DEFAULT);
    }

    public GetCurrentTreeService(
            ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, ListingLimits limits) {
        this(projectRegistry, accessPolicy, limits, System::nanoTime);
    }

    GetCurrentTreeService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, ListingLimits limits,
            LongSupplier nanoTime) {
        this.limits = Objects.requireNonNull(limits, "limits must not be null");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime must not be null");
        this.pathResolver = new ProjectPathResolver(projectRegistry);
        this.accessPolicy = Objects.requireNonNull(accessPolicy, "accessPolicy must not be null");
    }

    public ListingLimits limits() {
        return limits;
    }

    public ListingResult<Map<String, TreeEntryType>> get(String projectName, Path directoryPath) throws IOException {
        ListingBudget budget = new ListingBudget(limits, nanoTime, "entries");

        Objects.requireNonNull(projectName, "projectName must not be null");
        Objects.requireNonNull(directoryPath, "directoryPath must not be null");

        log.debug("Starting current tree retrieval: projectName={}, directoryPath={}", projectName, directoryPath);

        Path realDirectory = pathResolver.resolve(projectName, directoryPath);

        accessPolicy.checkAccess(projectName, realDirectory);

        if (!Files.isDirectory(realDirectory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("directory path must point to a directory: " + realDirectory);
        }

        SequencedMap<String, TreeEntryType> entries = new LinkedHashMap<>();

        try (DirectoryStream<Path> children = Files.newDirectoryStream(realDirectory)) {
            Iterator<Path> iterator = children.iterator();

            while (budget.active() && iterator.hasNext() && budget.visit()) {
                Path entry = iterator.next();

                try {
                    Path realEntry = pathResolver.resolve(projectName, entry);

                    if (accessPolicy.isExcluded(projectName, realEntry)) {
                        continue;
                    }

                    BasicFileAttributes attributes = CanonicalPaths.readSafeAttributes(realEntry);

                    TreeEntryType type;

                    if (attributes.isDirectory()) {
                        type = TreeEntryType.DIRECTORY;
                    } else if (attributes.isRegularFile()) {
                        type = TreeEntryType.FILE;
                    } else {
                        continue;
                    }

                    String path = realEntry.toString();

                    if (!entries.containsKey(path)) {
                        long bytes = JsonSize.measure(Map.of(path, type.name())) - 2;

                        if (!budget.add(bytes)) {
                            break;
                        }

                        entries.put(path, type);
                    }
                } catch (IOException | SecurityException exception) {
                    if (!(exception instanceof ProjectPathViolationException)
                            && !accessPolicy.isExcludedFromDiagnostics(projectName, entry)) {
                        budget.recordUnclassifiedEntry();
                    }

                    log.debug("Skipping unsafe or inaccessible directory entry: filePath={}", entry, exception);
                }
            }
        } catch (DirectoryIteratorException exception) {
            throw exception.getCause();
        }

        log.debug("Current tree retrieval completed: projectName={}, directoryPath={}, entries={}", projectName,
                realDirectory, entries.size());

        List<ListingLimitReason> reasons = budget.finish(entries::pollLastEntry);

        return new ListingResult<>(Map.copyOf(entries), reasons, budget.skipped());
    }
}
