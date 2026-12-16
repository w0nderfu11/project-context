package io.github.w0nderfu11.projectcontext.core.services.search.content;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.w0nderfu11.projectcontext.core.services.limits.TraversalLimits;
import org.junit.jupiter.api.Test;

class ContentSearchLimitsTest {
    @Test
    void shouldRejectResponseSmallerThanSummary() {
        int minimum = Math.toIntExact(ContentSearchLimits.ENVELOPE_BYTES);

        assertThrows(IllegalArgumentException.class, () -> limits(minimum - 1));
    }

    @Test
    void shouldAcceptExactSummarySize() {
        int minimum = Math.toIntExact(ContentSearchLimits.ENVELOPE_BYTES);

        assertEquals(minimum, limits(minimum).responseBytes());
    }

    @Test
    void shouldInitializeDefaultLimitsWithEnoughSpaceForSummary() {
        ContentSearchLimits limits = ContentSearchLimits.DEFAULT;

        assertEquals(256 * 1024, limits.responseBytes());
        assertTrue(limits.responseBytes() >= ContentSearchLimits.ENVELOPE_BYTES);
    }

    private ContentSearchLimits limits(int responseBytes) {
        return new ContentSearchLimits(20, 1, 100, 10, 20, responseBytes, 4, TraversalLimits.DEFAULT);
    }
}
