package io.github.w0nderfu11.projectcontext.application.contentsearch;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.ContextLine;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.FileResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Match;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Skipped;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.MatchMode;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.SearchLimitReason;
import io.github.w0nderfu11.projectcontext.filesystem.ProjectPathViolationException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessDeniedException;
import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyConfiguration;
import io.github.w0nderfu11.projectcontext.policy.config.PolicyRules;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.FilterReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.MalformedInputException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SuppressWarnings("UnnecessaryUnicodeEscape")
class SearchContentServiceTest {

    private static final List<String> EXTENSIONS = List.of("txt");

    @TempDir
    Path tempDir;

    @Test
    void shouldRejectNullRegistry() {
        assertThrows(
                NullPointerException.class,
                () -> new SearchContentService(null)
        );
    }

    @Test
    void shouldRejectNullAccessPolicy() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        assertThrows(
                NullPointerException.class,
                () -> new SearchContentService(registry, null)
        );
    }

    @Test
    void shouldRejectNullProjectName() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                NullPointerException.class,
                () -> service.search(
                        null,
                        "X",
                        EXTENSIONS,
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectBlankProjectName() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        " ",
                        "X",
                        EXTENSIONS,
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectNullQuery() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                NullPointerException.class,
                () -> search(service, null)
        );
    }

    @Test
    void shouldRejectBlankQuery() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> search(service, " ")
        );
    }

    @Test
    void shouldRejectQueryAboveMaximumLength() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> search(service, "X".repeat(1025))
        );
    }

    @Test
    void shouldAcceptMaximumQueryLength() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertTrue(search(service, "X".repeat(1024)).files().isEmpty());
    }

    @Test
    void shouldRejectNullExtensions() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                NullPointerException.class,
                () -> service.search(
                        "project",
                        "X",
                        null,
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectEmptyExtensions() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of(),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectNullExtensionElement() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                NullPointerException.class,
                () -> service.search(
                        "project",
                        "X",
                        Arrays.asList("txt", null),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectNegativeContext() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        EXTENSIONS,
                        null,
                        null,
                        null,
                        -1
                )
        );
    }

    @Test
    void shouldRejectContextAboveMaximum() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        EXTENSIONS,
                        null,
                        null,
                        null,
                        6
                )
        );
    }

    @Test
    void shouldRejectBlankExtension() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of(" "),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectExtensionWithLeadingDot() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of(".txt"),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectExtensionWithAsterisk() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of("*.txt"),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectExtensionWithQuestionMark() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of("t?t"),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectExtensionWithCharacterClass() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of("[jt]s"),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectExtensionWithPathSeparator() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "X",
                        List.of("src/txt"),
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldApplyMatchModeAndCaseSensitivityOncePerPhysicalLine() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(
                root,
                "a.TXT",
                """
                          \u0422\u041e\u0427\u041a\u0410.+ \u0442\u043e\u0447\u043a\u0430.+ \s
                        \u0422\u043e\u0447\u043a\u0430123
                        \u0442\u043e\u0447\u043a\u0430"""
        );

        ContentSearchResult literal = search(service, "\u0422\u043e\u0447\u043a\u0430.+");

        assertEquals(1, literal.summary().totalMatches());
        assertEquals(
                "  \u0422\u041e\u0427\u041a\u0410.+ \u0442\u043e\u0447\u043a\u0430.+  ",
                literal.files().getFirst().matches().getFirst().lineContent()
        );

        for (MatchMode mode : MatchMode.values()) {
            String query = mode == MatchMode.REGEX
                    ? "\u0442\u043e\u0447\u043a\u0430[0-9]+"
                    : "\u0442\u043e\u0447\u043a\u0430123";
            assertEquals(
                    1,
                    service.search(
                            "project",
                            query,
                            EXTENSIONS,
                            null,
                            mode,
                            false,
                            null
                    ).summary().totalMatches()
            );
            assertEquals(
                    0,
                    service.search(
                            "project",
                            query,
                            EXTENSIONS,
                            null,
                            mode,
                            true,
                            null
                    ).summary().totalMatches()
            );
        }

        assertTrue(search(service, "123\n\u0442\u043e\u0447\u043a\u0430").files().isEmpty());
    }

    @Test
    void shouldRejectInvalidRegexBeforeTraversal() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "[",
                        EXTENSIONS,
                        root.resolve("missing"),
                        MatchMode.REGEX,
                        true,
                        0
                )
        );
    }

    @Test
    void shouldRejectLookaroundBeforeTraversal() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "(?=x)",
                        EXTENSIONS,
                        root.resolve("missing"),
                        MatchMode.REGEX,
                        true,
                        0
                )
        );
    }

    @Test
    void shouldRejectBackreferenceBeforeTraversal() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "project",
                        "(x)\\1",
                        EXTENSIONS,
                        root.resolve("missing"),
                        MatchMode.REGEX,
                        true,
                        0
                )
        );
    }

    @Test
    void shouldMatchLiteralUnicodeCasePairsWithoutChangingLineText() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        String line = "prefix \uD801\uDC00\u03C2. suffix";
        write(root, "a.txt", line);

        ContentSearchResult result = search(service, "\uD801\uDC28\u03A3.");

        assertEquals(1, result.summary().totalMatches());
        assertEquals(
                line,
                result.files().getFirst().matches().getFirst().lineContent()
        );
        assertTrue(search(service, "\uD801\uDC28\u03A3*").files().isEmpty());
    }

    @Test
    void shouldSearchRecursivelyInDeterministicOrderAndHonorScope() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        Path last = write(root, "Z.txt", "X");
        Path nested = write(root, "a/nested/b.JaVa", "X");
        Path first = write(root, "a/A.Txt", "X");
        write(root, "a/skip.log", "X");
        write(root, "a/no-match.txt", "");
        List<String> extensions = List.of("JAVA", "txt");

        ContentSearchResult result = service.search(
                "project",
                "X",
                extensions,
                null,
                null,
                null,
                null
        );

        assertEquals(
                List.of(first.toString(), nested.toString(), last.toString()),
                result.files().stream().map(FileResult::filePath).toList()
        );
        assertEquals(4, result.summary().filesScanned());
        assertFalse(result.summary().truncated());
        assertEquals(
                result,
                service.search(
                        "project",
                        "X",
                        extensions,
                        root,
                        null,
                        null,
                        null
                )
        );
        assertEquals(
                2,
                service.search(
                        "project",
                        "X",
                        extensions,
                        root.resolve("a"),
                        null,
                        null,
                        null
                ).files().size()
        );
        assertThrows(
                UnsupportedOperationException.class,
                result.files()::clear
        );
        assertThrows(
                UnsupportedOperationException.class,
                result.files().getFirst().matches()::clear
        );
    }

    @Test
    void shouldPreserveNumberedContextWithZeroLines() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                0
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 0);
    }

    @Test
    void shouldPreserveNumberedContextWithOneLine() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                1
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 1);
    }

    @Test
    void shouldPreserveNumberedContextWithTwoLines() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                2
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 2);
    }

    @Test
    void shouldPreserveNumberedContextWithThreeLines() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                3
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 3);
    }

    @Test
    void shouldPreserveNumberedContextWithFourLines() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                4
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 4);
    }

    @Test
    void shouldPreserveNumberedContextWithFiveLines() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\r\n\rX\n  tail  \rX");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                5
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(
                List.of(1L, 3L, 5L),
                matches.stream().map(Match::lineNumber).toList()
        );

        assertContextAtFileBoundaries(matches, 5);
    }

    @Test
    void shouldConsumeOversizedLinesWithoutLosingPhysicalPositions() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        String exact = "X".repeat(5000);
        write(
                root,
                "a.txt",
                exact + "\n" + "X".repeat(2_000_000) + "\nX\n" + "a".repeat(5001)
        );

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                true,
                2
        );
        List<Match> matches = result.files().getFirst().matches();

        assertEquals(exact, matches.getFirst().lineContent());
        assertEquals(
                List.of(new ContextLine(3, "X")),
                matches.getFirst().contextAfter()
        );
        assertEquals(
                List.of(new ContextLine(1, exact)),
                matches.getLast().contextBefore()
        );
        assertEquals(2, result.summary().skipped().oversizedLines());
        assertTrue(result.files().getFirst().truncated());
        assertTrue(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldLimitOversizedLineTruncationToTheAffectedFile() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "a".repeat(5001) + "\nX");
        write(root, "b.txt", "X");

        ContentSearchResult result = search(service, "X");

        assertTrue(result.files().getFirst().truncated());
        assertFalse(result.files().getLast().truncated());
        assertTrue(result.summary().truncated());
        assertEquals(2, result.summary().totalMatches());
        assertEquals(new Skipped(0, 0, 1, 0), result.summary().skipped());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldDiscardProvisionalMatchesAfterReadFailure() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Path bad = write(
                root,
                "b.txt",
                "X\n" + "a".repeat(10_000)
        );
        Path first = write(root, "a.txt", "X");
        Path last = write(root, "c.txt", "X");

        SearchContentService service = serviceWithReadFailure(registry, bad, false);

        ContentSearchResult result = search(service, "X");

        assertEquals(
                List.of(first.toString(), last.toString()),
                result.files().stream().map(FileResult::filePath).toList()
        );
        assertEquals(3, result.summary().filesScanned());
        assertEquals(2, result.summary().filesMatched());
        assertEquals(2, result.summary().totalMatches());
        assertEquals(new Skipped(1, 0, 0, 0), result.summary().skipped());
        assertTrue(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldDiscardProvisionalMatchesAfterCloseFailure() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Path bad = write(
                root,
                "b.txt",
                "X\n".repeat(30)
        );
        Path first = write(root, "a.txt", "X");
        Path last = write(root, "c.txt", "X");

        SearchContentService service = serviceWithReadFailure(registry, bad, true);

        ContentSearchResult result = search(service, "X");

        assertEquals(
                List.of(first.toString(), last.toString()),
                result.files().stream().map(FileResult::filePath).toList()
        );
        assertEquals(3, result.summary().filesScanned());
        assertEquals(2, result.summary().filesMatched());
        assertEquals(2, result.summary().totalMatches());
        assertEquals(new Skipped(1, 0, 0, 0), result.summary().skipped());
        assertTrue(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldLeaveTheResponseBudgetAvailableAfterCloseFailure() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);
        String line = "X" + "\u0001".repeat(4_999);
        String content = (line + "\n").repeat(8);
        Path good = write(root, "b.txt", content);
        ContentSearchResult completed = search(service(root), "X");
        Path failed = write(root, "a.txt", content);
        SearchContentService service = serviceWithReadFailure(registry, failed, true);

        ContentSearchResult result = search(service, "X");

        assertEquals(good.toString(), completed.files().getFirst().filePath());
        assertEquals(completed.files(), result.files());
        assertEquals(2, result.summary().filesScanned());
        assertEquals(1, result.summary().filesMatched());
        assertEquals(8, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
        assertEquals(new Skipped(1, 0, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldRollBackOnlyTheMalformedFileAndContinue() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        Path invalid = write(root, "b.txt", "X\n" + "padding\n".repeat(6000));
        Files.write(
                invalid,
                new byte[]{(byte) 0xC3, 0x28},
                StandardOpenOption.APPEND
        );
        Path first = write(root, "a.txt", "X");
        Path last = write(root, "c.txt", "X");

        ContentSearchResult result = search(service, "X");

        assertEquals(
                List.of(first.toString(), last.toString()),
                result.files().stream().map(FileResult::filePath).toList()
        );
        assertEquals(new Skipped(0, 1, 0, 0), result.summary().skipped());
        assertEquals(3, result.summary().filesScanned());
        assertEquals(2, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
    }

    @Test
    void shouldKeepContextAtFileLimitAndContinueWithNextFile() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        write(root, "a.txt", "X\n".repeat(30) + "tail\nX");
        write(root, "b.txt", "X");

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                2
        );
        FileResult file = result.files().getFirst();

        assertTrue(file.truncated());
        assertEquals(30, file.matches().size());
        assertEquals(
                List.of(new ContextLine(31, "tail"), new ContextLine(32, "X")),
                file.matches().getLast().contextAfter()
        );
        assertFalse(result.files().getLast().truncated());
        assertEquals(31, result.summary().totalMatches());
        assertEquals(
                List.of(SearchLimitReason.FILE_MATCH_LIMIT),
                result.summary().limitReasons()
        );
    }

    @Test
    void shouldStopAtTotalLimit() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        for (int i = 0; i < 6; i++) {
            write(root, i + ".txt", "X\n".repeat(40));
        }

        ContentSearchResult result = search(service, "X");

        assertEquals(4, result.summary().filesScanned());
        assertEquals(100, result.summary().totalMatches());
        assertEquals(10, result.files().getLast().matches().size());
        assertEquals(
                List.of(
                        SearchLimitReason.FILE_MATCH_LIMIT,
                        SearchLimitReason.TOTAL_MATCH_LIMIT
                ),
                result.summary().limitReasons()
        );
    }

    @Test
    void shouldBoundCompleteEscapedUtf8JsonIncludingFinalMetadata() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        String line = "X\"\\\t\u0001\ud83d\ude00\u6f22".repeat(600);

        for (int i = 0; i < 4; i++) {
            write(root, "\u0442\u0435\u0441\u0442" + i + ".txt", (line + "\n").repeat(30));
        }

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                5
        );
        byte[] json = new ObjectMapper().writeValueAsBytes(result);

        assertTrue(json.length <= 262_144);
        assertTrue(json.length > 100_000);
        assertEquals(
                List.of(SearchLimitReason.RESPONSE_SIZE_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(
                result.files().stream().mapToInt(file -> file.matches().size()).sum(),
                result.summary().totalMatches()
        );
        assertTrue(result.summary().truncated());
    }

    @Test
    void shouldReturnCompletedMatchesWhenDeadlineExpiresDuringOversizedLine()
            throws IOException {

        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Path path = write(root, "a.txt", "X\n" + "z".repeat(1_000_000));
        SearchContentService service = serviceWithContextDeadline(registry, path);

        ContentSearchResult result = search(service, "X");

        assertEquals(1, result.summary().totalMatches());
        assertTrue(result.files().getFirst().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
    }

    @Test
    void shouldKeepConcurrentRequestsIndependent() throws Exception {
        Path root = createProject();
        ProjectRegistry registry = registry(root);
        Path path = write(root, "a.txt", "X\n".repeat(65));
        CountDownLatch readers = new CountDownLatch(2);
        SearchContentService service = new SearchContentService(
                registry,
                emptyPolicy(registry),
                () -> 0L,
                new SearchContentService.FileReads() {

                    @Override
                    Reader open(Path file) throws IOException {
                        readers.countDown();

                        try {
                            assertTrue(readers.await(5, TimeUnit.SECONDS));
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IOException(e);
                        }

                        return super.open(file);
                    }
                }
        );

        try (ExecutorService executor =
                     Executors.newVirtualThreadPerTaskExecutor()) {

            Future<ContentSearchResult> hits =
                    executor.submit(() -> search(service, "X"));
            Future<ContentSearchResult> misses =
                    executor.submit(() -> search(service, "Y"));

            ContentSearchResult found = hits.get(10, TimeUnit.SECONDS);
            ContentSearchResult missing = misses.get(10, TimeUnit.SECONDS);

            assertEquals(1, found.files().size());
            FileResult file = found.files().getFirst();
            assertEquals(path.toString(), file.filePath());
            assertTrue(file.truncated());
            assertEquals(30, file.matches().size());

            for (int i = 0; i < file.matches().size(); i++) {
                assertEquals(
                        new Match(i + 1, "X", List.of(), List.of()),
                        file.matches().get(i)
                );
            }

            assertEquals(1, found.summary().filesScanned());
            assertEquals(1, found.summary().filesMatched());
            assertEquals(30, found.summary().totalMatches());
            assertTrue(found.summary().truncated());
            assertEquals(
                    List.of(SearchLimitReason.FILE_MATCH_LIMIT),
                    found.summary().limitReasons()
            );
            assertEquals(new Skipped(0, 0, 0, 0), found.summary().skipped());

            assertTrue(missing.files().isEmpty());
            assertFalse(missing.summary().truncated());
            assertEquals(1, missing.summary().filesScanned());
            assertEquals(0, missing.summary().filesMatched());
            assertEquals(0, missing.summary().totalMatches());
            assertTrue(missing.summary().limitReasons().isEmpty());
            assertEquals(new Skipped(0, 0, 0, 0), missing.summary().skipped());
        }
    }

    @Test
    void shouldDiscardProvisionalMatchesAndLimitsWhenCloseFailsAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);
        Path first = write(root, "a.txt", "X");
        Path failed = write(root, "b.txt", "X\n".repeat(30) + "z".repeat(20_000));
        write(root, "c.txt", "X");
        SearchContentService service = serviceWithContextDeadline(
                registry,
                failed,
                new IOException("close failed")
        );

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                1
        );

        assertEquals(
                List.of(
                        new FileResult(
                                first.toString(),
                                false,
                                List.of(new Match(1, "X", List.of(), List.of()))
                        )
                ),
                result.files()
        );
        assertEquals(2, result.summary().filesScanned());
        assertEquals(1, result.summary().filesMatched());
        assertEquals(1, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(new Skipped(1, 0, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldDiscardPendingResponseSizeLimitWhenCloseFailsAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);
        String largeMatch = "X" + "\u0001".repeat(4999);

        for (int i = 0; i < 8; i++) {
            write(root, i + ".txt", largeMatch);
        }

        ContentSearchResult completed = search(service(root), "X");
        Path last = write(root, "z.txt", "X\nsmall\n" + largeMatch + "\n" + "z".repeat(20_000));
        SearchContentService service = serviceWithContextDeadline(
                registry,
                last,
                new IOException("close failed")
        );

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                1
        );

        assertEquals(completed.files(), result.files());
        assertEquals(9, result.summary().filesScanned());
        assertEquals(8, result.summary().filesMatched());
        assertEquals(8, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(new Skipped(1, 0, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldCountEncodingFailureOnCloseDuringDeadlineSeparately() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);
        Path failed = write(root, "a.txt", "X\n" + "z".repeat(20_000));
        SearchContentService service = serviceWithContextDeadline(
                registry,
                failed,
                new MalformedInputException(1)
        );

        ContentSearchResult result = search(service, "X");

        assertTrue(result.files().isEmpty());
        assertEquals(1, result.summary().filesScanned());
        assertEquals(0, result.summary().filesMatched());
        assertEquals(0, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(new Skipped(0, 1, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldKeepDetectedMatchWithoutFollowingContextAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Path path = write(
                root,
                "a.txt",
                "before\nX\n" + "z".repeat(20_000)
        );
        SearchContentService service = serviceWithContextDeadline(registry, path);

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                2
        );
        List<ContextLine> after = List.of();
        assertEquals(
                List.of(
                        new FileResult(
                                path.toString(),
                                true,
                                List.of(
                                        new Match(
                                                2,
                                                "X",
                                                List.of(new ContextLine(1, "before")),
                                                after
                                        )
                                )
                        )
                ),
                result.files()
        );
        assertEquals(1, result.summary().filesScanned());
        assertEquals(1, result.summary().filesMatched());
        assertEquals(1, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(new Skipped(0, 0, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldKeepDetectedMatchWithPartialFollowingContextAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Path path = write(
                root,
                "a.txt",
                "before\nX\nafter\n" + "z".repeat(20_000)
        );
        SearchContentService service = serviceWithContextDeadline(registry, path);

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                2
        );
        List<ContextLine> after = List.of(new ContextLine(3, "after"));
        assertEquals(
                List.of(
                        new FileResult(
                                path.toString(),
                                true,
                                List.of(
                                        new Match(
                                                2,
                                                "X",
                                                List.of(new ContextLine(1, "before")),
                                                after
                                        )
                                )
                        )
                ),
                result.files()
        );
        assertEquals(1, result.summary().filesScanned());
        assertEquals(1, result.summary().filesMatched());
        assertEquals(1, result.summary().totalMatches());
        assertTrue(result.summary().truncated());
        assertEquals(
                List.of(SearchLimitReason.TIME_LIMIT),
                result.summary().limitReasons()
        );
        assertEquals(new Skipped(0, 0, 0, 0), result.summary().skipped());
    }

    @Test
    void shouldApplyFileAndTotalLimitsToTheMatchRetainedAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        write(root, "a.txt", "X\n".repeat(25));
        write(root, "b.txt", "X\n".repeat(25));
        write(root, "c.txt", "X\n".repeat(20));
        Path last = write(root, "d.txt", "X\n".repeat(30) + "z".repeat(20_000));
        SearchContentService service = serviceWithContextDeadline(registry, last);

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                1
        );

        assertEquals(100, result.summary().totalMatches());
        assertEquals(4, result.summary().filesMatched());
        assertTrue(result.files().getLast().truncated());
        assertEquals(
                30,
                result.files().getLast().matches().getLast().lineNumber()
        );
        assertEquals(
                List.of(
                        SearchLimitReason.FILE_MATCH_LIMIT,
                        SearchLimitReason.TOTAL_MATCH_LIMIT,
                        SearchLimitReason.TIME_LIMIT
                ),
                result.summary().limitReasons()
        );
    }

    @Test
    void shouldRespectResponseSizeWhenRetainingAMatchAtDeadline() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        String largeMatch = "X" + "\u0001".repeat(4999);

        for (int i = 0; i < 8; i++) {
            write(root, i + ".txt", largeMatch);
        }
        Path last = write(root, "z.txt", largeMatch + "\n" + "z".repeat(20_000));
        SearchContentService service = serviceWithContextDeadline(registry, last);

        ContentSearchResult result = service.search(
                "project",
                "X",
                EXTENSIONS,
                null,
                null,
                null,
                1
        );

        assertEquals(9, result.summary().filesScanned());
        assertEquals(8, result.summary().filesMatched());
        assertEquals(8, result.summary().totalMatches());
        assertEquals(
                List.of(
                        SearchLimitReason.TIME_LIMIT,
                        SearchLimitReason.RESPONSE_SIZE_LIMIT
                ),
                result.summary().limitReasons()
        );
        assertTrue(result.summary().truncated());
        assertTrue(
                new ObjectMapper().writeValueAsBytes(result).length <= 262_144
        );
    }

    @Test
    void shouldRejectUnknownProject() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> service.search(
                        "unknown",
                        "X",
                        EXTENSIONS,
                        null,
                        null,
                        null,
                        null
                )
        );
    }

    @Test
    void shouldRejectRelativeStartingDirectory() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> from(service, Path.of("relative"))
        );
    }

    @Test
    void shouldRejectTraversalInStartingDirectory() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                IllegalArgumentException.class,
                () -> from(service, root.resolve("foo/../bar"))
        );
    }

    @Test
    void shouldRejectStartingDirectoryOutsideRoot() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                ProjectPathViolationException.class,
                () -> from(service, root.getParent())
        );
    }

    @Test
    void shouldRejectMissingStartingDirectory() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assertThrows(
                NoSuchFileException.class,
                () -> from(service, root.resolve("missing"))
        );
    }

    @Test
    void shouldRejectFileAsStartingDirectory() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        Path file = write(root, "file.txt", "X");

        assertThrows(
                IllegalArgumentException.class,
                () -> from(service, file)
        );
    }

    @Test
    void shouldFilterBothPolicyScopesAndAllRuleTypesWithoutDisclosingThem() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        write(root, "private/deep/a.txt", "X");
        write(root, "hidden.txt", "X");
        write(root, "nested/ignored.txt", "X");
        write(root, "a.log", "X");
        Path visible = write(root, "visible.txt", "X");
        SearchContentService service = getSearchContentService(registry);

        ContentSearchResult result = service.search(
                "project",
                "X",
                List.of("log", "txt"),
                null,
                null,
                null,
                null
        );

        assertEquals(1, result.summary().filesScanned());
        assertEquals(
                visible.toString(),
                result.files().getFirst().filePath()
        );
        assertFalse(result.summary().truncated());
        assertEquals(new Skipped(0, 0, 0, 0), result.summary().skipped());
        assertThrows(
                ProjectAccessDeniedException.class,
                () -> from(service, root.resolve("private/deep"))
        );
    }

    private static SearchContentService getSearchContentService(ProjectRegistry registry) {
        PolicyRules global = new PolicyRules(
                List.of("hidden.txt"),
                List.of(".log"),
                List.of(),
                List.of()
        );
        PolicyRules project = new PolicyRules(
                List.of(),
                List.of(),
                List.of("nested/ignored.txt"),
                List.of("private")
        );

        return new SearchContentService(
                registry,
                new ProjectAccessPolicy(
                        registry,
                        new PolicyConfiguration(global, Map.of("project", project))
                )
        );
    }

    @Test
    void shouldFilterInternalExternalAndDanglingLinks() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        Path valid = write(root, "real/a.txt", "X");
        Path outside = Files.writeString(
                root.getParent().resolve("outside.txt"),
                "X"
        );

        try {
            Files.createSymbolicLink(root.resolve("internal.txt"), valid);
            Files.createSymbolicLink(root.resolve("external.txt"), outside);
            Files.createSymbolicLink(root.resolve("missing.txt"), root.resolve("absent"));
            Files.createSymbolicLink(root.resolve("linked-dir"), valid.getParent());
        } catch (IOException | UnsupportedOperationException | SecurityException exception) {
            assumeTrue(false, "Symbolic links unavailable");
        }

        ContentSearchResult result = search(service, "X");

        assertEquals(1, result.summary().filesScanned());
        assertFalse(result.summary().truncated());
        assertThrows(
                ProjectPathViolationException.class,
                () -> from(service, root.resolve("linked-dir"))
        );
    }

    @Test
    void shouldReportDisappearedEntriesUsingTheirObservedTypes() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        Files.createDirectory(root.resolve("file-only.txt"));
        write(root, "dir-only.txt", "X");
        Files.createDirectory(root.resolve("private"));
        write(root, "hidden.txt", "X");
        Path visible = write(root, "z.txt", "X");
        SearchContentService service = getSearchContentService(registry, visible);

        ContentSearchResult result = search(service, "X");

        assertEquals(1, result.summary().filesScanned());
        assertEquals(
                visible.toString(),
                result.files().getFirst().filePath()
        );
        assertEquals(new Skipped(1, 0, 0, 1), result.summary().skipped());
        assertTrue(result.summary().truncated());
    }

    private static SearchContentService getSearchContentService(ProjectRegistry registry, Path visible) {
        PolicyRules rules = new PolicyRules(
                List.of("file-only.txt", "hidden.txt"),
                List.of(),
                List.of(),
                List.of("dir-only.txt", "private")
        );
        ProjectAccessPolicy policy = new ProjectAccessPolicy(
                registry,
                new PolicyConfiguration(rules, Map.of())
        );

        return new SearchContentService(
                registry,
                policy,
                System::nanoTime,
                new SearchContentService.FileReads() {

                    @Override
                    BasicFileAttributes attributes(Path path) throws IOException {
                        BasicFileAttributes attributes = super.attributes(path);
                        if (!path.equals(visible)) {
                            Files.delete(path);
                        }

                        return attributes;
                    }
                }
        );
    }

    @Test
    void shouldHideUnclassifiedEntriesMatchingPossibleExclusions() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        write(root, "tree/child.txt", "X");
        write(root, "missing.txt", "X");
        Path visible = write(root, "z.txt", "X");
        PolicyRules rules = new PolicyRules(
                List.of("tree"),
                List.of(),
                List.of(),
                List.of("missing.txt")
        );
        ProjectAccessPolicy policy = new ProjectAccessPolicy(
                registry,
                new PolicyConfiguration(rules, Map.of())
        );

        SearchContentService service = serviceWithAttributeFailure(
                registry,
                policy,
                visible
        );

        ContentSearchResult result = search(service, "X");

        assertEquals(1, result.summary().filesScanned());
        assertEquals(1, result.summary().totalMatches());
        assertEquals(
                visible.toString(),
                result.files().getFirst().filePath()
        );
        assertEquals(
                new Skipped(0, 0, 0, 0),
                result.summary().skipped()
        );
        assertFalse(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldCountVisibleUnclassifiedEntriesAsIncomplete() throws IOException {
        Path root = createProject();
        ProjectRegistry registry = registry(root);

        write(root, "tree/child.txt", "X");
        write(root, "missing.txt", "X");
        Path visible = write(root, "z.txt", "X");
        PolicyRules rules = PolicyRules.empty();
        ProjectAccessPolicy policy = new ProjectAccessPolicy(
                registry,
                new PolicyConfiguration(rules, Map.of())
        );

        SearchContentService service = serviceWithAttributeFailure(registry, policy, visible);

        ContentSearchResult result = search(service, "X");

        assertEquals(1, result.summary().filesScanned());
        assertEquals(1, result.summary().totalMatches());
        assertEquals(
                visible.toString(),
                result.files().getFirst().filePath()
        );
        assertEquals(
                new Skipped(1, 0, 0, 1),
                result.summary().skipped()
        );
        assertTrue(result.summary().truncated());
        assertTrue(result.summary().limitReasons().isEmpty());
    }

    @Test
    void shouldContinueAfterLockedFileOnWindows() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assumeTrue(root.getFileSystem().getSeparator().equals("\\"));
        Path locked = write(root, "a.txt", "X");
        Path visible = write(root, "b.txt", "X");

        try (
                FileChannel channel = FileChannel.open(locked, StandardOpenOption.WRITE);
                FileLock ignored = channel.lock()
        ) {
            ContentSearchResult result = search(service, "X");

            assertEquals(
                    visible.toString(),
                    result.files().getFirst().filePath()
            );
            assertEquals(1, result.summary().totalMatches());
            assertEquals(
                    new Skipped(1, 0, 0, 0),
                    result.summary().skipped()
            );
            assertTrue(result.summary().truncated());
        }
    }

    @Test
    void shouldContinueAfterFileAndDirectoryAccessFailures() throws IOException {
        Path root = createProject();
        SearchContentService service = service(root);

        assumeTrue(
                root.getFileSystem().supportedFileAttributeViews().contains("posix")
        );
        Path file = write(root, "a.txt", "X");
        Path dir = write(root, "b/nested.txt", "X").getParent();
        write(root, "z.txt", "X");
        Set<PosixFilePermission> filePermissions = Files.getPosixFilePermissions(file);
        Set<PosixFilePermission> directoryPermissions = Files.getPosixFilePermissions(dir);

        try {
            Files.setPosixFilePermissions(
                    file,
                    PosixFilePermissions.fromString("---------")
            );
            Files.setPosixFilePermissions(
                    dir,
                    PosixFilePermissions.fromString("---------")
            );
            assumeTrue(!Files.isReadable(file) && !Files.isReadable(dir));

            ContentSearchResult result = search(service, "X");

            assertEquals(1, result.summary().totalMatches());
            assertEquals(
                    new Skipped(1, 0, 0, 1),
                    result.summary().skipped()
            );
            assertTrue(result.summary().truncated());
            assertThrows(
                    IOException.class,
                    () -> from(service, dir)
            );
        } finally {
            Files.setPosixFilePermissions(dir, directoryPermissions);
            Files.setPosixFilePermissions(file, filePermissions);
        }
    }

    private Path createProject() throws IOException {
        return Files.createDirectory(
                tempDir.toRealPath().resolve("project")
        );
    }

    private ProjectRegistry registry(Path root) throws IOException {
        return new ProjectRegistry(Map.of("project", root));
    }

    private SearchContentService service(Path root) throws IOException {
        return new SearchContentService(registry(root));
    }

    private void assertContextAtFileBoundaries(
            List<Match> matches,
            int context
    ) {
        List<ContextLine> lines = List.of(
                new ContextLine(1, "X"),
                new ContextLine(2, ""),
                new ContextLine(3, "X"),
                new ContextLine(4, "  tail  "),
                new ContextLine(5, "X")
        );

        for (Match match : matches) {
            int index = (int) match.lineNumber() - 1;

            assertEquals(
                    lines.subList(Math.max(0, index - context), index),
                    match.contextBefore()
            );
            assertEquals(
                    lines.subList(index + 1, Math.min(lines.size(), index + 1 + context)),
                    match.contextAfter()
            );
            assertThrows(
                    UnsupportedOperationException.class,
                    match.contextBefore()::clear
            );
        }
    }

    private SearchContentService serviceWithReadFailure(
            ProjectRegistry registry,
            Path bad,
            boolean failOnClose
    ) {
        return new SearchContentService(
                registry,
                emptyPolicy(registry),
                System::nanoTime,
                new SearchContentService.FileReads() {

                    @Override
                    Reader open(Path path) throws IOException {
                        Reader source = super.open(path);

                        if (!path.equals(bad)) {
                            return source;
                        }

                        return new FilterReader(source) {

                            private boolean read;

                            @Override
                            public int read(
                                    char[] buffer,
                                    int offset,
                                    int length
                            ) throws IOException {
                                if (read && !failOnClose) {
                                    throw new IOException("read failed");
                                }
                                read = true;
                                return super.read(buffer, offset, length);
                            }

                            @Override
                            public void close() throws IOException {
                                super.close();

                                if (failOnClose) {
                                    throw new IOException("close failed");
                                }
                            }
                        };
                    }
                }
        );
    }

    private SearchContentService serviceWithAttributeFailure(
            ProjectRegistry registry,
            ProjectAccessPolicy policy,
            Path visible
    ) {
        return new SearchContentService(
                registry,
                policy,
                System::nanoTime,
                new SearchContentService.FileReads() {

                    @Override
                    BasicFileAttributes attributes(Path path) throws IOException {
                        if (!path.equals(visible)) {
                            throw new IOException("attributes unavailable");
                        }

                        return super.attributes(path);
                    }
                }
        );
    }

    private ProjectAccessPolicy emptyPolicy(ProjectRegistry registry) {
        return new ProjectAccessPolicy(registry, PolicyConfiguration.empty());
    }

    private SearchContentService serviceWithContextDeadline(
            ProjectRegistry registry,
            Path target
    ) {
        return serviceWithContextDeadline(registry, target, null);
    }

    private SearchContentService serviceWithContextDeadline(
            ProjectRegistry registry,
            Path target,
            IOException closeFailure
    ) {
        AtomicLong clock = new AtomicLong();

        return new SearchContentService(
                registry,
                emptyPolicy(registry),
                clock::get,
                new SearchContentService.FileReads() {

                    @Override
                    Reader open(Path path) throws IOException {
                        Reader source = super.open(path);

                        if (!path.equals(target)) {
                            return source;
                        }

                        return new FilterReader(source) {

                            private int paddingRead;

                            @Override
                            public int read(
                                    char[] buffer,
                                    int offset,
                                    int length
                            ) throws IOException {
                                int count = super.read(buffer, offset, length);

                                for (int i = 0; i < count; i++) {
                                    if (buffer[offset + i] == 'z') {
                                        paddingRead++;
                                    }
                                }

                                if (paddingRead > 5_000) {
                                    clock.set(Duration.ofSeconds(30).toNanos());
                                }

                                return count;
                            }

                            @Override
                            public void close() throws IOException {
                                super.close();

                                if (closeFailure != null) {
                                    throw closeFailure;
                                }
                            }
                        };
                    }
                }
        );
    }

    private ContentSearchResult search(
            SearchContentService service,
            String query
    ) throws IOException {
        return service.search(
                "project",
                query,
                EXTENSIONS,
                null,
                null,
                null,
                null
        );
    }

    private void from(
            SearchContentService service,
            Path directory
    ) throws IOException {
        service.search(
                "project",
                "X",
                EXTENSIONS,
                directory,
                null,
                null,
                null
        );
    }

    private Path write(
            Path root,
            String name,
            String text
    ) throws IOException {
        Path path = root.resolve(name);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, text);
    }
}
