package io.github.w0nderfu11.projectcontext.core.services.limits;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ListingBudgetTest {
    @Test
    void shouldReserveSpaceForDiagnosticsAndTheLimitReason() {
        int minimum = Math.toIntExact(ListingBudget.MIN_RESPONSE_BYTES);

        assertThrows(IllegalArgumentException.class, () -> new ListingLimits(1, minimum - 1, TraversalLimits.DEFAULT));

        ListingLimits limits = new ListingLimits(1, minimum, TraversalLimits.DEFAULT);
        ListingBudget budget = new ListingBudget(limits, () -> 0L, "entries");
        budget.recordInaccessibleDirectory();
        budget.recordUnclassifiedEntry();

        List<String> entries = new ArrayList<>(List.of("entry"));

        assertTrue(budget.add(JsonSize.measure(Map.of("entry", "FILE")) - 2));
        assertFalse(budget.add(JsonSize.measure(Map.of("next", "FILE")) - 2));

        assertEquals(List.of(ListingLimitReason.RESULT_LIMIT), budget.finish(entries::removeLast));
        assertEquals(new ListingResult.Skipped(1, 1), budget.skipped());
    }

    @Test
    void shouldAccountForGrowingCountersAfterTheLastResult() throws IOException {
        ObjectMapper mapper = new ObjectMapper();
        String path = "x".repeat(100);
        List<String> paths = new ArrayList<>(List.of(path));
        int exact = mapper.writeValueAsBytes(Map.of(
                "paths", paths,
                "truncated", false,
                "limitReasons", List.of(),
                "skipped", new ListingResult.Skipped(0, 9))).length;
        ListingLimits limits = new ListingLimits(1, exact, TraversalLimits.DEFAULT);
        ListingBudget budget = new ListingBudget(limits, () -> 0L, "paths");

        assertTrue(budget.add(JsonSize.measure(path)));

        for (int i = 0; i < 10; i++) {
            budget.recordUnclassifiedEntry();
        }

        List<ListingLimitReason> reasons = budget.finish(paths::removeLast);

        assertTrue(paths.isEmpty());
        assertEquals(List.of(ListingLimitReason.RESPONSE_SIZE_LIMIT), reasons);
        assertEquals(new ListingResult.Skipped(0, 10), budget.skipped());
        assertTrue(mapper.writeValueAsBytes(Map.of(
                "paths", paths,
                "truncated", true,
                "limitReasons", reasons,
                "skipped", budget.skipped())).length <= exact);
    }
}
