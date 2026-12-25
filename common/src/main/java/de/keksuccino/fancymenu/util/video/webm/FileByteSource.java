package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

/**
 * A video in a local file. Reads ahead, so many small reads in a row are cheap. The file isn't memory mapped, because Windows can't delete or replace mapped files.<br>
 * Interrupting a thread that reads closes the source, like always with a {@link FileChannel}.
 */
public final class FileByteSource implements ByteSource {

    private static final int BUFFER_SIZE = 64 * 1024;
    /** How much gets read after a jump to another position. Searching something in the file jumps a lot and only needs a few bytes each time. */
    private static final int JUMP_READ_SIZE = 8 * 1024;
    /** The JDK copies file data through a direct buffer that is as large as the read, and keeps it as long as the thread lives. So large reads get split. */
    private static final int MAX_READ_SIZE = 256 * 1024;

    private final FileChannel channel;
    private final long size;
    private final byte[] buffer = new byte[BUFFER_SIZE];
    private long bufferPosition;
    private int bufferedBytes;
    /** Where the last read from the file ended. */
    private long filePosition;

    public FileByteSource(@NotNull Path file) throws IOException {
        this.channel = FileChannel.open(file, StandardOpenOption.READ);
        try {
            this.size = this.channel.size();
        } catch (IOException ex) {
            this.channel.close();
            throw ex;
        }
    }

    @Override
    public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
        if (length == 0) return 0;
        long bufferOffset = position - this.bufferPosition;
        if (bufferOffset < 0 || bufferOffset >= this.bufferedBytes) {
            if (length >= BUFFER_SIZE) return this.readFile(position, target, offset, Math.min(length, MAX_READ_SIZE));
            int readSize = (position == this.filePosition) ? BUFFER_SIZE : Math.max(length, JUMP_READ_SIZE);
            // Stays empty if the read fails
            this.bufferedBytes = 0;
            int count = this.readFile(position, this.buffer, 0, readSize);
            if (count <= 0) return -1;
            this.bufferPosition = position;
            this.bufferedBytes = count;
            bufferOffset = 0;
        }
        int count = Math.min(length, this.bufferedBytes - (int) bufferOffset);
        System.arraycopy(this.buffer, (int) bufferOffset, target, offset, count);
        return count;
    }

    private int readFile(long position, byte[] target, int offset, int length) throws IOException {
        int count = this.channel.read(ByteBuffer.wrap(target, offset, length), position);
        if (count > 0) this.filePosition = position + count;
        return count;
    }

    @Override
    public long size() {
        return this.size;
    }

    @Override
    public void close() throws IOException {
        this.channel.close();
    }

}
