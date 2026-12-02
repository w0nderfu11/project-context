package io.github.w0nderfu11.projectcontext.application.contentsearch;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.FileResult;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Match;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Skipped;
import io.github.w0nderfu11.projectcontext.application.contentsearch.dto.ContentSearchResult.Summary;
import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.SearchLimitReason;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

final class ContentSearchAccumulator {

    private static final int MAX_RESPONSE_BYTES = 262_144;
    private static final int MAX_TOTAL_MATCHES = 100;
    private static final int MAX_FILE_MATCHES = 30;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final long ENVELOPE_BYTES = serializedSize(
            new ContentSearchResult(
                    List.of(),
                    new Summary(
                            Long.MAX_VALUE,
                            MAX_TOTAL_MATCHES,
                            MAX_TOTAL_MATCHES,
                            false,
                            List.of(SearchLimitReason.values()),
                            new Skipped(
                                    Long.MAX_VALUE,
                                    Long.MAX_VALUE,
                                    Long.MAX_VALUE,
                                    Long.MAX_VALUE
                            )
                    )
            )
    );

    private final List<FileResult> files = new ArrayList<>();
    private final EnumSet<SearchLimitReason> reasons =
            EnumSet.noneOf(SearchLimitReason.class);

    private long filesScanned;
    private long unreadableFiles;
    private long invalidEncodingFiles;
    private long oversizedLines;
    private long inaccessibleDirectories;

    private long usedBytes = ENVELOPE_BYTES;
    private int totalMatches;

    FileMatches beginFile(String path) {
        filesScanned++;

        return new FileMatches(path);
    }

    void recordUnreadableFile() {
        unreadableFiles++;
    }

    void recordInvalidEncodingFile() {
        invalidEncodingFiles++;
    }

    void recordInaccessibleDirectory() {
        inaccessibleDirectories++;
    }

    void timedOut() {
        reasons.add(SearchLimitReason.TIME_LIMIT);
    }

    boolean finished() {
        return reasons.contains(SearchLimitReason.TOTAL_MATCH_LIMIT)
                || reasons.contains(SearchLimitReason.RESPONSE_SIZE_LIMIT);
    }

    ContentSearchResult result() {
        boolean incomplete = !reasons.isEmpty()
                || unreadableFiles != 0
                || invalidEncodingFiles != 0
                || oversizedLines != 0
                || inaccessibleDirectories != 0;

        return new ContentSearchResult(
                files,
                new Summary(
                        filesScanned,
                        files.size(),
                        totalMatches,
                        incomplete,
                        List.copyOf(reasons),
                        new Skipped(
                                unreadableFiles,
                                invalidEncodingFiles,
                                oversizedLines,
                                inaccessibleDirectories
                        )
                )
        );
    }

    final class FileMatches {

        private final String path;
        private final List<Match> matches = new ArrayList<>();
        private final EnumSet<SearchLimitReason> limits =
                EnumSet.noneOf(SearchLimitReason.class);

        private long bytes;
        private boolean skippedLine;

        private FileMatches(String path) {
            this.path = path;
            bytes = serializedSize(
                    new FileResult(
                            path,
                            false,
                            List.of()
                    )
            ) + (files.isEmpty() ? 0 : 1);
        }

        void skipOversizedLine() {
            oversizedLines++;
            skippedLine = true;
        }

        boolean add(Match match) {
            long additional = serializedSize(match)
                    + (matches.isEmpty() ? 0 : 1);

            if (usedBytes + bytes + additional > MAX_RESPONSE_BYTES) {
                limits.add(SearchLimitReason.RESPONSE_SIZE_LIMIT);

                return false;
            }

            matches.add(match);
            bytes += additional;

            if (matches.size() == MAX_FILE_MATCHES) {
                limits.add(SearchLimitReason.FILE_MATCH_LIMIT);
            }

            if (totalMatches + matches.size() == MAX_TOTAL_MATCHES) {
                limits.add(SearchLimitReason.TOTAL_MATCH_LIMIT);
            }

            return limits.isEmpty();
        }

        void retain(boolean interrupted) {
            reasons.addAll(limits);

            if (!matches.isEmpty()) {
                files.add(
                        new FileResult(
                                path,
                                interrupted || skippedLine || !limits.isEmpty(),
                                matches
                        )
                );
                usedBytes += bytes;
                totalMatches += matches.size();
            }
        }
    }

    private static long serializedSize(Object value) {
        ByteCounter counter = new ByteCounter();

        try {
            MAPPER.writeValue(counter, value);
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Could not measure search result",
                    exception
            );
        }

        return counter.bytes;
    }

    private static final class ByteCounter extends OutputStream {

        private long bytes;

        @Override
        public void write(int value) {
            bytes++;
        }

        @Override
        public void write(
                byte[] buffer,
                int offset,
                int length
        ) {
            bytes += length;
        }
    }
}
