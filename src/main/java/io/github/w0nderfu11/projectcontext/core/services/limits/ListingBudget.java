package io.github.w0nderfu11.projectcontext.core.services.limits;

import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult.Skipped;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

public final class ListingBudget {
    private static final Skipped MAX_SKIPPED = new Skipped(Integer.MAX_VALUE, Integer.MAX_VALUE);

    static final long MIN_RESPONSE_BYTES = Arrays.stream(ListingLimitReason.values())
            .mapToLong(reason -> envelopeBytes("entries", List.of(reason), MAX_SKIPPED))
            .max()
            .orElseThrow();

    private final String field;
    private final ListingLimits limits;
    private final TraversalBudget traversal;
    private final Deque<Long> sizes = new ArrayDeque<>();
    private final long initialBytes;
    private ListingLimitReason reason;
    private long bytes;
    private int inaccessibleDirectories;
    private int unclassifiedEntries;

    public ListingBudget(ListingLimits limits, LongSupplier nanoTime, String field) {
        this.field = field;
        this.limits = limits;
        traversal = new TraversalBudget(limits.traversal(), nanoTime);
        initialBytes = envelopeBytes(field, List.of(), skipped());
        bytes = initialBytes;
    }

    public void recordInaccessibleDirectory() {
        inaccessibleDirectories++;
    }

    public void recordUnclassifiedEntry() {
        unclassifiedEntries++;
    }

    public Skipped skipped() {
        return new Skipped(inaccessibleDirectories, unclassifiedEntries);
    }

    public boolean active() {
        if (reason == null && traversal.expired()) {
            reason = ListingLimitReason.TIME_LIMIT;
        }

        return reason == null;
    }

    public boolean visit() {
        if (active() && !traversal.visit()) {
            reason = ListingLimitReason.ENTRY_VISIT_LIMIT;
        }

        return reason == null;
    }

    public boolean add(long itemBytes) {
        if (!active()) {
            return false;
        }

        long additional = itemBytes + (sizes.isEmpty() ? 0 : 1);

        if (sizes.size() == limits.results()) {
            reason = ListingLimitReason.RESULT_LIMIT;
        } else if (bytes + additional > limits.responseBytes()) {
            reason = ListingLimitReason.RESPONSE_SIZE_LIMIT;
        } else {
            sizes.addLast(additional);
            bytes += additional;
        }

        return reason == null;
    }

    public List<ListingLimitReason> finish(Runnable removeLast) {
        if (active()) {
            long overhead = envelopeBytes(field, List.of(), skipped()) - initialBytes;

            if (bytes + overhead <= limits.responseBytes()) {
                return List.of();
            }

            reason = ListingLimitReason.RESPONSE_SIZE_LIMIT;
        }

        List<ListingLimitReason> reasons = List.of(reason);
        long overhead = envelopeBytes(field, reasons, skipped()) - initialBytes;

        while (bytes + overhead > limits.responseBytes()) {
            bytes -= sizes.removeLast();
            removeLast.run();
        }

        return reasons;
    }

    private static long envelopeBytes(String field, List<ListingLimitReason> reasons, Skipped skipped) {
        return JsonSize.measure(Map.of(
                field, List.of(),
                "truncated", !reasons.isEmpty(),
                "limitReasons", reasons,
                "skipped", skipped));
    }
}
