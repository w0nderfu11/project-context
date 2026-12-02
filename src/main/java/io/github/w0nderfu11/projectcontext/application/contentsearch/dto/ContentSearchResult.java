package io.github.w0nderfu11.projectcontext.application.contentsearch.dto;

import io.github.w0nderfu11.projectcontext.application.contentsearch.enums.SearchLimitReason;

import java.util.List;

public record ContentSearchResult(
        List<FileResult> files,
        Summary summary
) {

    public ContentSearchResult {
        files = List.copyOf(files);
    }

    public record FileResult(
            String filePath,
            boolean truncated,
            List<Match> matches
    ) {

        public FileResult {
            matches = List.copyOf(matches);
        }
    }

    public record Match(
            long lineNumber,
            String lineContent,
            List<ContextLine> contextBefore,
            List<ContextLine> contextAfter
    ) {

        public Match {
            contextBefore = List.copyOf(contextBefore);
            contextAfter = List.copyOf(contextAfter);
        }
    }

    public record ContextLine(
            long lineNumber,
            String lineContent
    ) {
    }

    public record Summary(
            long filesScanned,
            int filesMatched,
            int totalMatches,
            boolean truncated,
            List<SearchLimitReason> limitReasons,
            Skipped skipped
    ) {

        public Summary {
            limitReasons = List.copyOf(limitReasons);
        }
    }

    public record Skipped(
            long unreadableFiles,
            long invalidEncodingFiles,
            long oversizedLines,
            long inaccessibleDirectories
    ) {
    }
}
