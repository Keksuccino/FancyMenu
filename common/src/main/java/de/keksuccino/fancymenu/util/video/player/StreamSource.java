package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.threading.FancyMenuThreads;
import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;

/**
 * A video from a stream, like a web video or a video in a resource pack. The stream gets copied into a temporary file in the background, because playing a video needs access
 * to any position. The video can already play while that still goes on, and readers wait for the parts that aren't there yet.<br><br>
 *
 * The file gets deleted when the source gets closed. On Linux and macOS its name disappears right after opening it, and Windows also deletes it when the game crashes.
 */
final class StreamSource extends WebmSource {

    private static final int COPY_BUFFER_SIZE = 64 * 1024;
    private static final int READ_BUFFER_SIZE = 32 * 1024;
    /** When a download is too slow, playback waits until there is a bit more, so it doesn't stop again right away. */
    private static final int REBUFFER_SIZE = 1024 * 1024;
    private static final int MAX_FILE_ATTEMPTS = 16;

    private final StreamOpener opener;
    private final Path directory;
    private final boolean closeWhileReading;

    // Guarded by this object
    private boolean started;
    @Nullable
    private FileChannel file;
    @Nullable
    private InputStream stream;
    private long copied;
    private boolean complete;
    @Nullable
    private IOException problem;
    private boolean closed;
    private int waitingReaders;

    /**
     * @param opener Gets called in the background.
     * @param directory Where the temporary file goes.
     * @param closeWhileReading If the stream allows to get closed while another thread waits for its next bytes. Otherwise, it gets closed after the next bytes arrived.
     */
    StreamSource(@NotNull StreamOpener opener, @NotNull Path directory, boolean closeWhileReading) {
        this.opener = opener;
        this.directory = directory;
        this.closeWhileReading = closeWhileReading;
    }

    @Override
    @NotNull
    protected synchronized ByteSource openBytes(@NotNull BooleanSupplier cancelled) throws ClosedChannelException {
        if (this.closed) throw new ClosedChannelException();
        if (!this.started) FancyMenuThreads.startDaemonThread(this::copy, "VideoStreamLoader");
        this.started = true;
        return new Reader(cancelled);
    }

    private void copy() {
        try (InputStream in = this.opener.open()) {
            FileChannel file = createFile(this.directory);
            synchronized (this) {
                this.file = file;
                this.stream = in;
                // Closing the source didn't see the file yet
                if (this.closed) file.close();
            }
            byte[] buffer = new byte[COPY_BUFFER_SIZE];
            long position = 0L;
            int count;
            while ((count = in.read(buffer)) >= 0) {
                ByteBuffer bytes = ByteBuffer.wrap(buffer, 0, count);
                while (bytes.hasRemaining()) position += file.write(bytes, position);
                synchronized (this) {
                    if (this.closed) return;
                    this.copied = position;
                    this.notifyAll();
                }
            }
            synchronized (this) {
                this.complete = true;
                this.notifyAll();
            }
        } catch (Throwable ex) {
            // No matter what went wrong, the readers must not wait forever
            synchronized (this) {
                this.problem = new LoadingException(ex);
                this.notifyAll();
            }
        } finally {
            synchronized (this) {
                this.stream = null;
            }
        }
    }

    @NotNull
    private static FileChannel createFile(@NotNull Path directory) throws IOException {
        for (int attempt = 1; ; attempt++) {
            Path path = directory.resolve("video_" + Long.toHexString(ThreadLocalRandom.current().nextLong()) + ".tmp");
            try {
                return FileChannel.open(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.READ, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE);
            } catch (FileAlreadyExistsException ex) {
                if (attempt >= MAX_FILE_ATTEMPTS) throw ex;
            }
        }
    }

    @Override
    public synchronized boolean isStalled() {
        return this.waitingReaders > 0;
    }

    @Override
    public synchronized void wakeWaitingReaders() {
        this.notifyAll();
    }

    @Override
    public void close() {
        FileChannel file;
        InputStream stream;
        boolean opened;
        synchronized (this) {
            if (this.closed) return;
            this.closed = true;
            opened = this.started;
            file = this.file;
            stream = this.closeWhileReading ? this.stream : null;
            this.notifyAll();
        }
        super.close();
        try {
            if (file != null) file.close();
            if (stream != null) stream.close();
            if (!opened) this.opener.discard();
        } catch (IOException ignored) {
            // Nobody needs the file or the rest of the stream anymore
        }
    }

    /**
     * Waits until there is something to read at the position.
     *
     * @return How many bytes are there, or 0 at the end of the video.
     */
    private synchronized long awaitBytes(long position, @NotNull BooleanSupplier cancelled) throws IOException {
        long required = position + 1L;
        while (true) {
            if (this.closed) throw new ClosedChannelException();
            if (this.copied >= required) return this.copied - position;
            if (this.complete) return Math.max(0L, this.copied - position);
            if (this.problem != null) throw this.problem;
            if (cancelled.getAsBoolean()) throw new PacketReader.CancelledException("Waiting for more of the video got cancelled");
            // There is nothing to keep playing while the first bytes get loaded, so there is no reason to wait for more than needed then
            if (position > 0L) required = position + REBUFFER_SIZE;
            this.waitingReaders++;
            try {
                this.wait();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                throw new PacketReader.CancelledException("Waiting for more of the video got interrupted");
            } finally {
                this.waitingReaders--;
            }
        }
    }

    /**
     * Opens the stream that contains the video.
     */
    @FunctionalInterface
    interface StreamOpener {

        @NotNull
        InputStream open() throws IOException;

        /**
         * Gets called instead of {@link #open()} if the video gets closed before anything of it got read.
         */
        default void discard() throws IOException {
        }

    }

    /**
     * For a stream that is open already, so it has to get closed even if nobody reads it.
     */
    record OpenStream(@NotNull InputStream stream) implements StreamOpener {

        @Override
        @NotNull
        public InputStream open() {
            return this.stream;
        }

        @Override
        public void discard() throws IOException {
            this.stream.close();
        }

    }

    /**
     * The stream couldn't get opened or stopped before its end.
     */
    @SuppressWarnings("serial")
    static final class LoadingException extends IOException {

        LoadingException(@NotNull Throwable cause) {
            super("Failed to load the video", cause);
        }

    }

    /**
     * Reads the part of the file that is there already, with its own read ahead buffer.
     */
    private final class Reader implements ByteSource {

        private final BooleanSupplier cancelled;
        private final byte[] buffer = new byte[READ_BUFFER_SIZE];
        private long bufferPosition;
        private int bufferedBytes;

        private Reader(@NotNull BooleanSupplier cancelled) {
            this.cancelled = cancelled;
        }

        @Override
        public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
            if (length == 0) return 0;
            long bufferOffset = position - this.bufferPosition;
            if ((bufferOffset < 0L) || (bufferOffset >= this.bufferedBytes)) {
                long available = StreamSource.this.awaitBytes(position, this.cancelled);
                if (available == 0L) return -1;
                if (length >= READ_BUFFER_SIZE) return StreamSource.this.file.read(ByteBuffer.wrap(target, offset, (int) Math.min(available, Math.min(length, COPY_BUFFER_SIZE))), position);
                this.bufferedBytes = 0;
                int count = StreamSource.this.file.read(ByteBuffer.wrap(this.buffer, 0, (int) Math.min(available, READ_BUFFER_SIZE)), position);
                if (count <= 0) return -1;
                this.bufferPosition = position;
                this.bufferedBytes = count;
                bufferOffset = 0L;
            }
            int count = Math.min(length, this.bufferedBytes - (int) bufferOffset);
            System.arraycopy(this.buffer, (int) bufferOffset, target, offset, count);
            return count;
        }

        @Override
        public long size() {
            synchronized (StreamSource.this) {
                return StreamSource.this.complete ? StreamSource.this.copied : -1L;
            }
        }

        @Override
        public long available(long position) {
            synchronized (StreamSource.this) {
                return StreamSource.this.complete ? Long.MAX_VALUE : Math.max(0L, StreamSource.this.copied - position);
            }
        }

        @Override
        public void close() {
        }

    }

}
