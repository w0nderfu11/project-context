package io.github.w0nderfu11.projectcontext.core.services.search.content;

import io.github.w0nderfu11.projectcontext.core.services.limits.JsonSize;
import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalLimits;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Skipped;
import io.github.w0nderfu11.projectcontext.core.services.search.content.ContentSearchResult.Summary;
import java.util.List;
import java.util.Objects;

public record ContentSearchLimits(int queryLength, int contextLines, int lineLength, int fileMatches,
        int totalMatches, int responseBytes, int bufferedEntries, TraversalLimits traversal) {
    static final long ENVELOPE_BYTES = JsonSize.measure(
            new ContentSearchResult(
                    List.of(),
                    new Summary(Long.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE, false,
                            List.of(SearchLimitReason.values()),
                            new Skipped(
                                    Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE, Long.MAX_VALUE))));

    public static final ContentSearchLimits DEFAULT = new ContentSearchLimits(
            1_024, 5, 5_000, 30, 100, 256 * 1024, 10_000, TraversalLimits.DEFAULT);

    public ContentSearchLimits {
        Objects.requireNonNull(traversal, "traversal must not be null");

        if (queryLength < 1 || contextLines < 0 || lineLength < 1
                || fileMatches < 1 || totalMatches < 1
                || bufferedEntries < 1) {
            throw new IllegalArgumentException("Invalid content search limits");
        }

        if (responseBytes < ENVELOPE_BYTES) {
            throw new IllegalArgumentException("Response limit cannot hold the content search summary");
        }
    }
}
