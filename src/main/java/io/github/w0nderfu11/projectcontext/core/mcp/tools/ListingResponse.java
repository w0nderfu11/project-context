package io.github.w0nderfu11.projectcontext.core.mcp.tools;

import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimitReason;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingLimits;
import io.github.w0nderfu11.projectcontext.core.services.limits.ListingResult;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

final class ListingResponse {
    private ListingResponse() {
    }

    static String description(ListingLimits limits) {
        return ". Returns up to " + limits.results() + " results, visits up to "
                + limits.traversal().visitedEntries() + " entries and allows "
                + limits.responseBytes() + " structured bytes within "
                + limits.traversal().timeout().toMillis() + " ms. "
                + "Check truncated and limitReasons for resource limits and skipped for filesystem errors.";
    }

    static Map<String, Object> schema(String field, Map<String, Object> items) {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        field, items,
                        "skipped", Map.of(
                                "type", "object",
                                "properties", Map.of(
                                        "inaccessibleDirectories", Map.of("type", "integer", "minimum", 0),
                                        "unclassifiedEntries", Map.of("type", "integer", "minimum", 0)),
                                "required", List.of("inaccessibleDirectories", "unclassifiedEntries"),
                                "additionalProperties", false),
                        "truncated", Map.of("type", "boolean"),
                        "limitReasons", Map.of(
                                "type", "array",
                                "items", Map.of(
                                        "type", "string",
                                        "enum", Arrays.stream(ListingLimitReason.values())
                                                .map(Enum::name)
                                                .toList()))),
                "required", List.of(field, "truncated", "limitReasons", "skipped"),
                "additionalProperties", false);
    }

    static Map<String, Object> output(String field, Object items, ListingResult<?> result) {
        return Map.of(
                field, items,
                "truncated", result.truncated(),
                "limitReasons", result.limitReasons().stream().map(Enum::name).toList(),
                "skipped", Map.of(
                        "inaccessibleDirectories", result.skipped().inaccessibleDirectories(),
                        "unclassifiedEntries", result.skipped().unclassifiedEntries()));
    }
}
