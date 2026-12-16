package io.github.w0nderfu11.projectcontext.core.services.search.content;

import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import io.github.w0nderfu11.projectcontext.core.application.configuration.policy.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathResolver;
import io.github.w0nderfu11.projectcontext.core.infrastructure.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalBudget;
import io.github.w0nderfu11.projectcontext.core.services.search.content.BoundedLineReader.Line;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchAccumulator.FileMatches;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.ContextLine;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Match;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.function.LongSupplier;
import java.util.function.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SearchContentService {
    private static final Logger log = LoggerFactory.getLogger(SearchContentService.class);

    private final ProjectPathResolver pathResolver;
    private final ProjectAccessPolicy accessPolicy;
    private final LongSupplier nanoTime;
    private final FileReads fileReads;
    private final ContentSearchLimits limits;

    public SearchContentService(ProjectRegistry projectRegistry) {
        this(projectRegistry, new ProjectAccessPolicy(projectRegistry, PolicyConfiguration.empty()));
    }

    public SearchContentService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy) {
        this(projectRegistry, accessPolicy, System::nanoTime);
    }

    SearchContentService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, LongSupplier nanoTime) {
        this(projectRegistry, accessPolicy, nanoTime, new FileReads());
    }

    SearchContentService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, LongSupplier nanoTime,
            FileReads fileReads) {
        this(projectRegistry, accessPolicy, nanoTime, fileReads, ContentSearchLimits.DEFAULT);
    }

    public SearchContentService(
            ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy, ContentSearchLimits limits) {
        this(projectRegistry, accessPolicy, System::nanoTime, new FileReads(), limits);
    }

    private SearchContentService(ProjectRegistry projectRegistry, ProjectAccessPolicy accessPolicy,
            LongSupplier nanoTime, FileReads fileReads, ContentSearchLimits limits) {
        this.limits = Objects.requireNonNull(limits, "limits must not be null");
        this.pathResolver = new ProjectPathResolver(projectRegistry);
        this.accessPolicy = Objects.requireNonNull(accessPolicy, "accessPolicy must not be null");
        this.nanoTime = Objects.requireNonNull(nanoTime, "nanoTime must not be null");
        this.fileReads = Objects.requireNonNull(fileReads, "fileReads must not be null");
    }

    public ContentSearchLimits limits() {
        return limits;
    }

    public ContentSearchResult search(String projectName, String query, List<String> extensions,
            Path directoryPath, MatchMode matchMode, Boolean caseSensitive, Integer contextLines) throws IOException {
        TraversalBudget budget = new TraversalBudget(limits.traversal(), nanoTime);

        Objects.requireNonNull(projectName, "projectName must not be null");

        int context = contextLines == null ? 0 : contextLines;

        if (context < 0 || context > limits.contextLines()) {
            throw new IllegalArgumentException("contextLines must be between 0 and " + limits.contextLines());
        }

        Predicate<String> matches = matcher(query, matchMode, Boolean.TRUE.equals(caseSensitive));
        Set<String> suffixes = normalizeExtensions(extensions);
        Path root = pathResolver.getRoot(projectName);
        Path start = pathResolver.resolve(projectName, directoryPath == null ? root : directoryPath);

        if (accessPolicy.isExcluded(projectName, start)) {
            throw new ProjectAccessDeniedException("Access to search directory denied");
        }

        if (!Files.isDirectory(start, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("directoryPath must point to a directory");
        }

        log.debug("Starting content search");

        ContentSearchAccumulator result = new ContentSearchAccumulator(limits);
        Runnable checkDeadline = () -> {
            if (budget.expired()) {
                throw new SearchStopped(SearchLimitReason.TIME_LIMIT);
            }
        };

        try {
            List<Entry> pending = new ArrayList<>();
            collectEntries(projectName, start, true, suffixes, result, checkDeadline, budget, pending);

            while (!pending.isEmpty() && !result.finished()) {
                checkDeadline.run();
                Entry entry = pending.removeLast();

                try {
                    Path path = pathResolver.resolve(projectName, entry.path());

                    if (accessPolicy.isExcluded(projectName, path)) {
                        continue;
                    }

                    if (entry.directory()) {
                        collectEntries(projectName, path, false, suffixes, result, checkDeadline, budget, pending);
                    } else if (fileReads.attributes(path).isRegularFile()) {
                        scanFile(projectName, path, matches, context, result, checkDeadline);
                    } else {
                        result.recordUnreadableFile();
                    }
                } catch (ProjectPathViolationException ignored) {
                } catch (IOException | SecurityException e) {
                    if (accessPolicy.isExcludedFromDiagnostics(projectName, entry.path(), entry.directory())) {
                        continue;
                    }

                    if (entry.directory()) {
                        result.recordInaccessibleDirectory();
                    } else {
                        result.recordUnreadableFile();
                    }
                }
            }

            checkDeadline.run();
        } catch (SearchStopped stopped) {
            result.stop(stopped.reason);
        }

        ContentSearchResult response = result.result();

        log.debug("Content search completed: filesScanned={}, matches={}, truncated={}",
                response.summary().filesScanned(), response.summary().totalMatches(), response.summary().truncated());

        return response;
    }

    private void collectEntries(String projectName, Path directory, boolean requestedDirectory,
            Set<String> suffixes, ContentSearchAccumulator result, Runnable checkDeadline,
            TraversalBudget budget, List<Entry> pending) throws IOException {
        int start = pending.size();
        checkDeadline.run();

        try (DirectoryStream<Path> stream = fileReads.entries(directory)) {
            Iterator<Path> iterator = stream.iterator();

            while (iterator.hasNext()) {
                checkDeadline.run();

                if (!budget.visit()) {
                    throw new SearchStopped(SearchLimitReason.ENTRY_VISIT_LIMIT);
                }

                Path child = iterator.next();

                try {
                    BasicFileAttributes attributes = fileReads.attributes(child);

                    if (attributes.isDirectory() || (attributes.isRegularFile() && hasExtension(child, suffixes))) {
                        if (pending.size() == limits.bufferedEntries()) {
                            throw new SearchStopped(SearchLimitReason.BUFFERED_ENTRY_LIMIT);
                        }

                        pending.add(new Entry(child, attributes.isDirectory()));
                    }
                } catch (IOException | SecurityException exception) {
                    if (accessPolicy.isExcludedFromDiagnostics(projectName, child)) {
                        continue;
                    }

                    result.recordUnclassifiedEntry();
                }
            }
        } catch (DirectoryIteratorException | IOException | SecurityException exception) {
            if (requestedDirectory) {
                if (exception instanceof DirectoryIteratorException failure) {
                    throw failure.getCause();
                }

                throw exception;
            }

            result.recordInaccessibleDirectory();
        }

        pending.subList(start, pending.size()).sort((right, left) -> {
            checkDeadline.run();
            String first = left.path().getFileName().toString();
            String second = right.path().getFileName().toString();
            int order = first.compareToIgnoreCase(second);

            return order == 0 ? first.compareTo(second) : order;
        });
    }

    private void scanFile(String projectName, Path path, Predicate<String> matches, int context,
            ContentSearchAccumulator result, Runnable checkDeadline) throws IOException {
        FileMatches file = result.beginFile(path.toString());
        Deque<Line> before = new ArrayDeque<>();
        Deque<Line> ahead = new ArrayDeque<>();
        Line pending = null;

        try (Reader reader = fileReads.open(path)) {
            BoundedLineReader lines = new BoundedLineReader(reader, checkDeadline, limits.lineLength());
            boolean eof = false;

            while (true) {
                checkDeadline.run();
                Line current = ahead.isEmpty() ? nextLine(lines, file) : ahead.removeFirst();

                if (current == null) {
                    break;
                }

                if (current.content() != null && matches.test(current.content())) {
                    if (file.exceedsMatchLimit()) {
                        break;
                    }

                    pending = current;

                    while (!eof && ahead.size() < context) {
                        checkDeadline.run();
                        Line next = nextLine(lines, file);

                        if (next == null) {
                            eof = true;
                        } else {
                            ahead.addLast(next);
                        }
                    }

                    checkDeadline.run();
                    boolean keepScanning = file.add(match(current, before, ahead));
                    pending = null;

                    if (!keepScanning) {
                        break;
                    }
                }

                if (context > 0) {
                    if (before.size() == context) {
                        before.removeFirst();
                    }

                    before.addLast(current);
                }
            }
        } catch (CharacterCodingException e) {
            result.recordInvalidEncodingFile();
            return;
        } catch (SearchStopped stopped) {
            for (Throwable failure : stopped.getSuppressed()) {
                if (failure instanceof CharacterCodingException) {
                    result.recordInvalidEncodingFile();
                    throw stopped;
                }

                if (failure instanceof IOException || failure instanceof SecurityException) {
                    if (!accessPolicy.isExcludedFromDiagnostics(projectName, path, false)) {
                        result.recordUnreadableFile();
                    }

                    throw stopped;
                }
            }

            if (pending != null) {
                file.add(match(pending, before, ahead));
            }

            file.retain(true);
            throw stopped;
        }

        file.retain(false);
    }

    private static Line nextLine(BoundedLineReader reader, FileMatches file) throws IOException {
        Line line = reader.next();

        if (line != null && line.content() == null) {
            file.skipOversizedLine();
        }

        return line;
    }

    private static Match match(Line current, Deque<Line> before, Deque<Line> ahead) {
        return new Match(current.number(), current.content(), contextLines(before), contextLines(ahead));
    }

    private static List<ContextLine> contextLines(Deque<Line> window) {
        return window.stream()
                .filter(line -> line.content() != null)
                .map(line -> new ContextLine(line.number(), line.content()))
                .toList();
    }

    private Predicate<String> matcher(String query, MatchMode mode, boolean sensitive) {
        Objects.requireNonNull(query, "query must not be null");

        if (query.isBlank() || query.length() > limits.queryLength()) {
            throw new IllegalArgumentException(
                    "query must contain 1 to " + limits.queryLength() + " characters and not be blank");
        }

        if (mode == MatchMode.REGEX) {
            try {
                Pattern pattern = Pattern.compile(query, sensitive ? 0 : Pattern.CASE_INSENSITIVE);

                return line -> pattern.matcher(line).find();
            } catch (PatternSyntaxException e) {
                throw new IllegalArgumentException("Invalid or unsupported regular expression", e);
            }
        }

        if (sensitive) {
            return line -> line.contains(query);
        }

        return line -> {
            int lastStart = line.length() - query.length();

            for (int start = 0; start <= lastStart; start++) {
                if (line.regionMatches(true, start, query, 0, query.length())) {
                    return true;
                }
            }

            return false;
        };
    }

    private static Set<String> normalizeExtensions(List<String> extensions) {
        Objects.requireNonNull(extensions, "extensions must not be null");

        if (extensions.isEmpty()) {
            throw new IllegalArgumentException("extensions must not be empty");
        }

        Set<String> suffixes = new HashSet<>();

        for (String extension : extensions) {
            Objects.requireNonNull(extension, "extension must not be null");

            if (extension.isBlank()
                    || extension.startsWith(".")
                    || !extension.equals(extension.strip())
                    || extension.chars().anyMatch(c -> "*?[]{}/\\".indexOf(c) >= 0)) {
                throw new IllegalArgumentException("Expected a file extension without a leading dot or wildcards");
            }

            suffixes.add("." + extension.toLowerCase(Locale.ROOT));
        }

        return suffixes;
    }

    private static boolean hasExtension(Path path, Set<String> suffixes) {
        String name = path.getFileName().toString().toLowerCase(Locale.ROOT);

        for (int dot = name.indexOf('.'); dot >= 0; dot = name.indexOf('.', dot + 1)) {
            if (suffixes.contains(name.substring(dot))) {
                return true;
            }
        }

        return false;
    }

    private record Entry(Path path, boolean directory) {
    }

    static class FileReads {
        DirectoryStream<Path> entries(Path directory) throws IOException {
            return Files.newDirectoryStream(directory);
        }

        BasicFileAttributes attributes(Path path) throws IOException {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        }

        Reader open(Path path) throws IOException {
            return new InputStreamReader(
                    Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS),
                    StandardCharsets.UTF_8.newDecoder());
        }
    }

    private static final class SearchStopped extends RuntimeException {
        private final SearchLimitReason reason;

        private SearchStopped(SearchLimitReason reason) {
            this.reason = reason;
        }
    }
}
