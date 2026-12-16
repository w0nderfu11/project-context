package io.github.w0nderfu11.projectcontext.core.services.limits;

import java.time.Duration;
import java.util.Objects;

public record TraversalLimits(int visitedEntries, Duration timeout) {
    public static final TraversalLimits DEFAULT = new TraversalLimits(100_000, Duration.ofSeconds(30));

    public TraversalLimits {
        Objects.requireNonNull(timeout, "timeout must not be null");

        if (visitedEntries < 1 || timeout.toNanos() <= 0) {
            throw new IllegalArgumentException("Invalid traversal limits");
        }
    }
}
