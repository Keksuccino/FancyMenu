package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.Closeable;
import java.io.IOException;

/**
 * Random access to the bytes of a video. The video doesn't have to be complete yet: a source that still downloads it lets reads wait until the bytes are there.<br>
 * Only one thread at a time reads from a source, but every thread can close it. That has to end a waiting read with an {@link IOException}. A source can also abort
 * waiting reads with an {@link IOException} without getting closed. {@link WebmDemuxer} can go on after that.
 */
public interface ByteSource extends Closeable {

    /**
     * Reads bytes at any position. Can return fewer bytes than asked for, like {@link java.io.InputStream#read(byte[], int, int)}.
     *
     * @return How many bytes got read, at least 1 if the length isn't 0, or -1 if the position is at or behind the end.
     */
    int read(long position, byte @NotNull [] target, int offset, int length) throws IOException;

    /**
     * Size of the complete video in bytes, or -1 as long as it isn't known. Never waits.
     */
    long size() throws IOException;

    /**
     * How many bytes in a row can get read from this position on without waiting for a download. Can be larger than the rest of the video. Never waits.
     */
    default long available(long position) throws IOException {
        return Long.MAX_VALUE;
    }

}
