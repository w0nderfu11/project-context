package io.github.w0nderfu11.projectcontext.core.services.limits;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.OutputStream;

public final class JsonSize {
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private JsonSize() {
    }

    public static long measure(Object value) {
        ByteCounter counter = new ByteCounter();

        try {
            MAPPER.writeValue(counter, value);
        } catch (IOException exception) {
            throw new IllegalStateException("Could not measure search result", exception);
        }

        return counter.bytes;
    }

    private static final class ByteCounter extends OutputStream {
        private long bytes;

        @Override
        public void write(int value) {
            bytes++;
        }

        @Override
        public void write(byte[] buffer, int offset, int length) {
            bytes += length;
        }
    }
}
