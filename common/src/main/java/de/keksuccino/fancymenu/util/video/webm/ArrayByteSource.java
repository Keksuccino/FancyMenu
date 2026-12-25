package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;

/**
 * A video that is completely in memory. The array doesn't get copied.
 */
public final class ArrayByteSource implements ByteSource {

    private final byte[] data;
    private volatile boolean closed;

    public ArrayByteSource(byte @NotNull [] data) {
        this.data = data;
    }

    @Override
    public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        if (this.closed) throw new ClosedChannelException();
        if (position >= this.data.length) return -1;
        int count = (int) Math.min(length, this.data.length - position);
        System.arraycopy(this.data, (int) position, target, offset, count);
        return count;
    }

    @Override
    public long size() {
        return this.data.length;
    }

    @Override
    public void close() {
        this.closed = true;
    }

}
