package io.github.w0nderfu11.projectcontext.core.services.limits;

import java.util.function.LongSupplier;

public final class TraversalBudget {
    private final LongSupplier nanoTime;
    private final long started;
    private final long timeoutNanos;
    private int remaining;

    public TraversalBudget(TraversalLimits limits, LongSupplier nanoTime) {
        this.nanoTime = nanoTime;
        started = nanoTime.getAsLong();
        timeoutNanos = limits.timeout().toNanos();
        remaining = limits.visitedEntries();
    }

    public boolean expired() {
        return nanoTime.getAsLong() - started >= timeoutNanos;
    }

    public boolean visit() {
        if (remaining == 0) {
            return false;
        }

        remaining--;
        return true;
    }
}
