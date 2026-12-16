package io.github.w0nderfu11.projectcontext.core.services.search.content;

import io.github.w0nderfu11.projectcontext.core.services.limits.JsonSize;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.FileResult;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Match;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Skipped;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Summary;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

final class ContentSearchAccumulator {
    private final ContentSearchLimits settings;
    private final List<FileResult> files = new ArrayList<>();
    private final EnumSet<SearchLimitReason> reasons = EnumSet.noneOf(SearchLimitReason.class);

    private long filesScanned;
    private long unreadableFiles;
    private long invalidEncodingFiles;
    private long oversizedLines;
    private long inaccessibleDirectories;
    private long unclassifiedEntries;

    private long usedBytes = ContentSearchLimits.ENVELOPE_BYTES;
    private int totalMatches;

    ContentSearchAccumulator(ContentSearchLimits settings) {
        this.settings = settings;
    }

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

    void recordUnclassifiedEntry() {
        unclassifiedEntries++;
    }

    void stop(SearchLimitReason reason) {
        reasons.add(reason);
    }

    boolean finished() {
        return reasons.contains(SearchLimitReason.TOTAL_MATCH_LIMIT)
                || reasons.contains(SearchLimitReason.RESPONSE_SIZE_LIMIT);
    }

    ContentSearchResult result() {
        return new ContentSearchResult(
                files,
                new Summary(
                        filesScanned,
                        files.size(),
                        totalMatches,
                        !reasons.isEmpty(),
                        List.copyOf(reasons),
                        new Skipped(unreadableFiles, invalidEncodingFiles, oversizedLines, inaccessibleDirectories,
                                unclassifiedEntries)));
    }

    final class FileMatches {
        private final String path;
        private final List<Match> matches = new ArrayList<>();
        private final EnumSet<SearchLimitReason> limits = EnumSet.noneOf(SearchLimitReason.class);

        private long bytes;

        private FileMatches(String path) {
            this.path = path;
            bytes = JsonSize.measure(new FileResult(path, false, List.of())) + (files.isEmpty() ? 0 : 1);
        }

        void skipOversizedLine() {
            oversizedLines++;
        }

        boolean exceedsMatchLimit() {
            if (matches.size() == settings.fileMatches()) {
                limits.add(SearchLimitReason.FILE_MATCH_LIMIT);

                return true;
            }

            if (totalMatches + matches.size() == settings.totalMatches()) {
                limits.add(SearchLimitReason.TOTAL_MATCH_LIMIT);

                return true;
            }

            return false;
        }

        boolean add(Match match) {
            long additional = JsonSize.measure(match) + (matches.isEmpty() ? 0 : 1);

            if (usedBytes + bytes + additional > settings.responseBytes()) {
                limits.add(SearchLimitReason.RESPONSE_SIZE_LIMIT);

                return false;
            }

            matches.add(match);
            bytes += additional;

            return true;
        }

        void retain(boolean interrupted) {
            reasons.addAll(limits);

            if (!matches.isEmpty()) {
                files.add(new FileResult(path, interrupted || !limits.isEmpty(), matches));
                usedBytes += bytes;
                totalMatches += matches.size();
            }
        }
    }
}
