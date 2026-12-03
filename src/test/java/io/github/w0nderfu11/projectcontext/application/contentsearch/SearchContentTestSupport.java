package io.github.w0nderfu11.projectcontext.application.contentsearch;

import io.github.w0nderfu11.projectcontext.policy.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.registry.ProjectRegistry;

import java.util.function.LongSupplier;

public final class SearchContentTestSupport {

    private SearchContentTestSupport() {
    }

    public static SearchContentService createWithClock(
            ProjectRegistry registry,
            ProjectAccessPolicy accessPolicy,
            LongSupplier clock
    ) {
        return new SearchContentService(
                registry,
                accessPolicy,
                clock
        );
    }
}
