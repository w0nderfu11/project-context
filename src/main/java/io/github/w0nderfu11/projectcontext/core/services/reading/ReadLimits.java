package io.github.w0nderfu11.projectcontext.core.services.reading;

public record ReadLimits(int fileBytes, int rangeBytes, int rangeLines, int scanBytes, int batchSize) {
    public static final ReadLimits DEFAULT = new ReadLimits(256 * 1024, 256 * 1024, 300, 8 * 1024 * 1024, 10);

    public ReadLimits {
        if (fileBytes < 1 || fileBytes == Integer.MAX_VALUE || rangeBytes < 1
                || rangeLines < 1 || scanBytes < 1 || batchSize < 1) {
            throw new IllegalArgumentException("Invalid read limits");
        }
    }
}
