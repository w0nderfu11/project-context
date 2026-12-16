package io.github.w0nderfu11.projectcontext.core.services.reading;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

final class RangeInputStream extends InputStream {
    private final SeekableByteChannel channel;
    private final int scanBytes;

    private int remaining;

    RangeInputStream(Path path, int scanBytes) throws IOException {
        channel = Files.newByteChannel(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS);
        this.scanBytes = scanBytes;
        remaining = scanBytes;
    }

    @Override
    public int read(byte[] buffer, int offset, int length) throws IOException {
        if (length == 0) {
            return 0;
        }

        if (remaining == 0) {
            if (channel.position() >= channel.size()) {
                return -1;
            }

            throw new IllegalArgumentException("file range exceeds maximum scan of " + scanBytes + " bytes");
        }

        int count = channel.read(ByteBuffer.wrap(buffer, offset, Math.min(remaining, length)));

        if (count > 0) {
            remaining -= count;
        }

        return count;
    }

    @Override
    public int read() throws IOException {
        byte[] buffer = new byte[1];
        return read(buffer, 0, 1) == -1 ? -1 : Byte.toUnsignedInt(buffer[0]);
    }

    @Override
    public void close() throws IOException {
        channel.close();
    }
}
