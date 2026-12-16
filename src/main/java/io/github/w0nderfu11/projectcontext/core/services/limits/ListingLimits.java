package io.github.w0nderfu11.projectcontext.core.services.limits;

import java.util.Objects;

public record ListingLimits(int results, int responseBytes, TraversalLimits traversal) {
    public static final ListingLimits DEFAULT = new ListingLimits(1_000, 256 * 1024, TraversalLimits.DEFAULT);

    public ListingLimits {
        Objects.requireNonNull(traversal, "traversal must not be null");

        if (results < 1 || responseBytes < ListingBudget.MIN_RESPONSE_BYTES) {
            throw new IllegalArgumentException("Invalid listing limits");
        }
    }
}
