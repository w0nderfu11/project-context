package io.github.w0nderfu11.projectcontext.application.contentsearch;

import com.google.re2j.Pattern;
import com.google.re2j.PatternSyntaxException;
import io.github.w0nderfu11.projectcontext.application.contentsearch.BoundedLineReader.Line;
import io.github.w0nderfu11.projectcontext.application.contentsearch.ContentSearchAccumulator.FileMatches;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.ContextLine;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Match;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.MatchMode;
import io.github.w0nderfu11.projectcontext.filesystem.ProjectPathResolver;
import io.github.w0nderfu11.projectcontext.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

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
import java.time.Duration;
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

public final class SearchContentService {

    private static final long TIME_LIMIT_NANOS =
            Duration.ofSeconds(30).toNanos();
    private static final int MAX_QUERY_LENGTH = 1_024;
    private static final int MAX_CONTEXT_LINES = 5;

    private static final Logger log =
            LoggerFactory.getLogger(SearchContentService.class);

    private final ProjectPathResolver pathResolver;
    private final ProjectAccessPolicy accessPolicy;
    private final LongSupplier nanoTime;
    private final FileReads fileReads;

    public SearchContentService(ProjectRegistry projectRegistry) {
        this(
                projectRegistry,
                new ProjectAccessPolicy(
                        projectRegistry,
                        PolicyConfiguration.empty()
                )
        );
    }

    public SearchContentService(
            ProjectRegistry projectRegistry,
            ProjectAccessPolicy accessPolicy
    ) {
        this(
                projectRegistry,
                accessPolicy,
                System::nanoTime
        );
    }

    SearchContentService(
            ProjectRegistry projectRegistry,
            ProjectAccessPolicy accessPolicy,
            LongSupplier nanoTime
    ) {
        this(
                projectRegistry,
                accessPolicy,
                nanoTime,
                new FileReads()
        );
    }

    SearchContentService(
            ProjectRegistry projectRegistry,
            ProjectAccessPolicy accessPolicy,
            LongSupplier nanoTime,
            FileReads fileReads
    ) {
        this.pathResolver = new ProjectPathResolver(projectRegistry);
        this.accessPolicy = Objects.requireNonNull(
                accessPolicy,
                "accessPolicy must not be null"
        );
        this.nanoTime = Objects.requireNonNull(
                nanoTime,
                "nanoTime must not be null"
        );
        this.fileReads = Objects.requireNonNull(
                fileReads,
                "fileReads must not be null"
        );
    }

    public ContentSearchResult search(
            String projectName,
            String query,
            List<String> extensions,
            Path directoryPath,
            MatchMode matchMode,
            Boolean caseSensitive,
            Integer contextLines
    ) throws IOException {
        long started = nanoTime.getAsLong();

        Objects.requireNonNull(
                projectName,
                "projectName must not be null"
        );

        int context = contextLines == null ? 0 : contextLines;

        if (context < 0 || context > MAX_CONTEXT_LINES) {
            throw new IllegalArgumentException(
                    "contextLines must be between 0 and 5"
            );
        }

        Predicate<String> matches = matcher(
                query,
                matchMode,
                Boolean.TRUE.equals(caseSensitive)
        );
        Set<String> suffixes = normalizeExtensions(extensions);
        Path root = pathResolver.getRoot(projectName);
        Path start = pathResolver.resolve(
                projectName,
                directoryPath == null ? root : directoryPath
        );

        if (accessPolicy.isExcluded(
                projectName,
                start
        )) {
            throw new ProjectAccessDeniedException(
                    "Access to search directory denied"
            );
        }

        if (!Files.isDirectory(
                start,
                LinkOption.NOFOLLOW_LINKS
        )) {
            throw new IllegalArgumentException(
                    "directoryPath must point to a directory"
            );
        }

        log.debug("Starting content search");

        ContentSearchAccumulator result = new ContentSearchAccumulator();
        Runnable checkDeadline = () -> {
            if (nanoTime.getAsLong() - started >= TIME_LIMIT_NANOS) {
                throw new SearchTimeout();
            }
        };

        try {
            Deque<Iterator<Entry>> directories = new ArrayDeque<>();
            directories.push(
                    entries(
                            projectName,
                            start,
                            suffixes,
                            result,
                            checkDeadline
                    ).iterator()
            );

            while (!directories.isEmpty() && !result.finished()) {
                checkDeadline.run();
                Iterator<Entry> entries = directories.peek();

                assert entries != null;
                if (!entries.hasNext()) {
                    directories.pop();
                    continue;
                }

                Entry entry = entries.next();

                try {
                    Path path = pathResolver.resolve(
                            projectName,
                            entry.path()
                    );

                    if (accessPolicy.isExcluded(
                            projectName,
                            path
                    )) {
                        continue;
                    }

                    if (entry.directory()) {
                        directories.push(
                                entries(
                                        projectName,
                                        path,
                                        suffixes,
                                        result,
                                        checkDeadline
                                ).iterator()
                        );
                    } else if (fileReads.attributes(path).isRegularFile()) {
                        scanFile(
                                projectName,
                                path,
                                matches,
                                context,
                                result,
                                checkDeadline
                        );
                    } else {
                        result.recordUnreadableFile();
                    }
                } catch (ProjectPathViolationException ignored) {
                } catch (IOException | SecurityException e) {
                    if (accessPolicy.isExcludedFromDiagnostics(
                            projectName,
                            entry.path(),
                            entry.directory()
                    )) {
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
        } catch (SearchTimeout timeout) {
            result.timedOut();
        }

        ContentSearchResult response = result.result();

        log.debug(
                "Content search completed: filesScanned={}, matches={}, truncated={}",
                response.summary().filesScanned(),
                response.summary().totalMatches(),
                response.summary().truncated()
        );

        return response;
    }

    private List<Entry> entries(
            String projectName,
            Path directory,
            Set<String> suffixes,
            ContentSearchAccumulator result,
            Runnable checkDeadline
    ) throws IOException {
        List<Entry> entries = new ArrayList<>();
        checkDeadline.run();

        try (DirectoryStream<Path> stream =
                     Files.newDirectoryStream(directory)) {

            for (Path child : stream) {
                checkDeadline.run();
                boolean candidate = hasExtension(child, suffixes);

                try {
                    BasicFileAttributes attributes = fileReads.attributes(child);

                    if (attributes.isDirectory()
                            || (candidate && attributes.isRegularFile())) {
                        entries.add(
                                new Entry(child, attributes.isDirectory())
                        );
                    }
                } catch (IOException | SecurityException e) {
                    if (accessPolicy.isExcludedFromDiagnostics(
                            projectName,
                            child
                    )) {
                        continue;
                    }

                    if (candidate) {
                        result.recordUnreadableFile();
                    } else {
                        result.recordInaccessibleDirectory();
                    }
                }
            }
        } catch (DirectoryIteratorException e) {
            throw e.getCause();
        }

        entries.sort((left, right) -> {
            checkDeadline.run();
            String first = left.path().getFileName().toString();
            String second = right.path().getFileName().toString();
            int order = first.compareToIgnoreCase(second);

            return order == 0 ? first.compareTo(second) : order;
        });

        return entries;
    }

    private void scanFile(
            String projectName,
            Path path,
            Predicate<String> matches,
            int context,
            ContentSearchAccumulator result,
            Runnable checkDeadline
    ) throws IOException {
        FileMatches file = result.beginFile(path.toString());
        Deque<Line> before = new ArrayDeque<>();
        Deque<Line> ahead = new ArrayDeque<>();
        Line pending = null;

        try (Reader reader = fileReads.open(path)) {
            BoundedLineReader lines = new BoundedLineReader(
                    reader,
                    checkDeadline
            );
            boolean eof = false;

            while (true) {
                checkDeadline.run();
                Line current = ahead.isEmpty()
                        ? nextLine(lines, file)
                        : ahead.removeFirst();

                if (current == null) {
                    break;
                }

                if (current.content() != null
                        && matches.test(current.content())) {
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
                    boolean keepScanning = file.add(
                            match(
                                    current,
                                    before,
                                    ahead
                            )
                    );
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
        } catch (SearchTimeout timeout) {
            for (Throwable failure : timeout.getSuppressed()) {
                if (failure instanceof CharacterCodingException) {
                    result.recordInvalidEncodingFile();
                    throw timeout;
                }

                if (failure instanceof IOException || failure instanceof SecurityException) {
                    if (!accessPolicy.isExcludedFromDiagnostics(
                            projectName,
                            path,
                            false
                    )) {
                        result.recordUnreadableFile();
                    }

                    throw timeout;
                }
            }

            if (pending != null) {
                file.add(
                        match(
                                pending,
                                before,
                                ahead
                        )
                );
            }

            file.retain(true);
            throw timeout;
        }

        file.retain(false);
    }

    private static Line nextLine(BoundedLineReader reader, FileMatches file)
            throws IOException {
        Line line = reader.next();

        if (line != null && line.content() == null) {
            file.skipOversizedLine();
        }

        return line;
    }

    private static Match match(
            Line current,
            Deque<Line> before,
            Deque<Line> ahead
    ) {
        return new Match(
                current.number(),
                current.content(),
                contextLines(before),
                contextLines(ahead)
        );
    }

    private static List<ContextLine> contextLines(Deque<Line> window) {
        return window.stream()
                .filter(line -> line.content() != null)
                .map(line -> new ContextLine(line.number(), line.content()))
                .toList();
    }

    private static Predicate<String> matcher(
            String query,
            MatchMode mode,
            boolean sensitive
    ) {
        Objects.requireNonNull(
                query,
                "query must not be null"
        );

        if (query.isBlank()
                || query.length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException(
                    "query must contain 1 to 1024 characters and not be blank"
            );
        }

        if (mode == MatchMode.REGEX) {
            try {
                Pattern pattern = Pattern.compile(
                        query,
                        sensitive ? 0 : Pattern.CASE_INSENSITIVE
                );

                return line -> pattern.matcher(line).find();
            } catch (PatternSyntaxException e) {
                throw new IllegalArgumentException(
                        "Invalid or unsupported regular expression",
                        e
                );
            }
        }

        if (sensitive) {
            return line -> line.contains(query);
        }

        return line -> {
            int lastStart = line.length() - query.length();

            for (int start = 0; start <= lastStart; start++) {
                if (line.regionMatches(
                        true,
                        start,
                        query,
                        0,
                        query.length()
                )) {
                    return true;
                }
            }

            return false;
        };
    }

    private static Set<String> normalizeExtensions(List<String> extensions) {
        Objects.requireNonNull(
                extensions,
                "extensions must not be null"
        );

        if (extensions.isEmpty()) {
            throw new IllegalArgumentException(
                    "extensions must not be empty"
            );
        }

        Set<String> suffixes = new HashSet<>();

        for (String extension : extensions) {
            Objects.requireNonNull(
                    extension,
                    "extension must not be null"
            );

            if (extension.isBlank()
                    || extension.startsWith(".")
                    || !extension.equals(extension.strip())
                    || extension.chars()
                            .anyMatch(c -> "*?[]{}/\\".indexOf(c) >= 0)) {
                throw new IllegalArgumentException(
                        "Expected a file extension without a leading dot or wildcards"
                );
            }

            suffixes.add("." + extension.toLowerCase(Locale.ROOT));
        }

        return suffixes;
    }

    private static boolean hasExtension(
            Path path,
            Set<String> suffixes
    ) {
        String name = path.getFileName()
                .toString()
                .toLowerCase(Locale.ROOT);

        for (int dot = name.indexOf('.');
             dot >= 0;
             dot = name.indexOf('.', dot + 1)) {
            if (suffixes.contains(name.substring(dot))) {
                return true;
            }
        }

        return false;
    }

    private record Entry(
            Path path,
            boolean directory
    ) {
    }

    static class FileReads {

        BasicFileAttributes attributes(Path path) throws IOException {
            return Files.readAttributes(
                    path,
                    BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS
            );
        }

        Reader open(Path path) throws IOException {
            return new InputStreamReader(
                    Files.newInputStream(
                            path,
                            StandardOpenOption.READ,
                            LinkOption.NOFOLLOW_LINKS
                    ),
                    StandardCharsets.UTF_8.newDecoder()
            );
        }
    }

    private static final class SearchTimeout extends RuntimeException {
    }
}
