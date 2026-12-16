package io.github.w0nderfu11.projectcontext.core.services.search.content;

import java.io.IOException;
import java.io.Reader;

final class BoundedLineReader {
    private final int maxLineLength;

    private final Reader reader;
    private final Runnable checkDeadline;
    private final char[] buffer = new char[4096];

    private int position;
    private int length;
    private long lineNumber;
    private boolean afterCarriageReturn;

    BoundedLineReader(Reader reader, Runnable checkDeadline) {
        this(reader, checkDeadline, ContentSearchLimits.DEFAULT.lineLength());
    }

    BoundedLineReader(Reader reader, Runnable checkDeadline, int maxLineLength) {
        this.maxLineLength = maxLineLength;
        this.reader = reader;
        this.checkDeadline = checkDeadline;
    }

    Line next() throws IOException {
        StringBuilder content = new StringBuilder();
        boolean oversized = false;

        while (true) {
            if (position == length) {
                checkDeadline.run();
                int count = reader.read(buffer);

                if (count == -1) {
                    if (content.isEmpty() && !oversized) {
                        return null;
                    }

                    break;
                }

                length = count;
                position = 0;
            }

            char current = buffer[position++];

            if (afterCarriageReturn) {
                afterCarriageReturn = false;

                if (current == '\n') {
                    continue;
                }
            }

            if (current == '\r' || current == '\n') {
                afterCarriageReturn = current == '\r';

                break;
            }

            if (!oversized) {
                if (content.length() == maxLineLength) {
                    oversized = true;
                } else {
                    content.append(current);
                }
            }
        }

        return new Line(++lineNumber, oversized ? null : content.toString());
    }

    record Line(long number, String content) {
    }
}
