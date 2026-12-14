package io.github.w0nderfu11.projectcontext.core.services.search.content;

import io.github.w0nderfu11.projectcontext.core.security.ProjectAccessPolicy;
import io.github.w0nderfu11.projectcontext.core.application.registry.ProjectRegistry;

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
