package io.github.w0nderfu11.projectcontext.core.services.limits;

import java.util.List;

public record ListingResult<T>(T items, List<ListingLimitReason> limitReasons, Skipped skipped) {
    public ListingResult {
        limitReasons = List.copyOf(limitReasons);
    }

    public boolean truncated() {
        return !limitReasons.isEmpty();
    }

    public record Skipped(int inaccessibleDirectories, int unclassifiedEntries) {
    }
}
