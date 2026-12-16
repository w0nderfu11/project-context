package io.github.w0nderfu11.projectcontext.core.services.reading;

import java.util.Objects;

public record BatchReadResult<T>(T request, String content, String error) {
    public BatchReadResult {
        Objects.requireNonNull(request, "request must not be null");

        if ((content == null) == (error == null)) {
            throw new IllegalArgumentException("Exactly one of content or error must be present");
        }

        if (error != null && error.isBlank()) {
            throw new IllegalArgumentException("error must not be blank");
        }
    }

    public static <T> BatchReadResult<T> success(T request, String content) {
        return new BatchReadResult<>(request, Objects.requireNonNull(content, "content must not be null"), null);
    }

    public static <T> BatchReadResult<T> failure(T request, String error) {
        return new BatchReadResult<>(request, null, Objects.requireNonNull(error, "error must not be null"));
    }
}
