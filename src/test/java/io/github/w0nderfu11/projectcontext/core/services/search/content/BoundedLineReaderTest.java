package io.github.w0nderfu11.projectcontext.core.services.search.content;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BoundedLineReaderTest {

    @Test
    void shouldRecognizeCrLfAcrossBufferBoundary() throws IOException {
        String text = "x".repeat(4095);
        BoundedLineReader reader = new BoundedLineReader(
                new StringReader(text + "\r\n\nlast\r"),
                () -> {
                }
        );

        assertEquals(
                new BoundedLineReader.Line(1, text),
                reader.next()
        );
        assertEquals(
                new BoundedLineReader.Line(2, ""),
                reader.next()
        );
        assertEquals(
                new BoundedLineReader.Line(3, "last"),
                reader.next()
        );
        assertNull(reader.next());
    }

    @Test
    void shouldDiscardOversizedUnterminatedLineAndCheckDeadlineDuringConsumption()
            throws IOException {

        AtomicInteger checks = new AtomicInteger();
        BoundedLineReader reader = new BoundedLineReader(
                new StringReader("a".repeat(25_000)),
                checks::incrementAndGet
        );

        assertEquals(
                new BoundedLineReader.Line(1, null),
                reader.next()
        );
        assertTrue(checks.get() > 3);
        assertNull(reader.next());
    }

    @Test
    void shouldReturnNoPhysicalLinesForEmptyFile() throws IOException {
        BoundedLineReader reader = new BoundedLineReader(
                new StringReader(""),
                () -> {
                }
        );

        assertNull(reader.next());
    }
}
