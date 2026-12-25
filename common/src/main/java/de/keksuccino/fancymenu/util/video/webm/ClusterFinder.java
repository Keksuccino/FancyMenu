package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Finds clusters without knowing where they are, by searching their ID in the raw bytes. That's needed for seeking without Cues and for going on after broken data.
 */
final class ClusterFinder {

    static final int NOT_FOUND = -1;

    private static final int SCAN_SIZE = 64 * 1024;
    /** Every scan starts with this size and gets faster from there. In broken files, the next cluster can be very close again and again. */
    private static final int MIN_SCAN_SIZE = 1024;
    /** The ID has 4 bytes and can start in the last byte of a scanned part, so its other bytes have to be there too. */
    private static final int ID_OVERLAP = 3;
    /** Leaves enough room for adding the times of blocks without an overflow. */
    private static final long MAX_TIME = 1L << 60;

    private final EbmlReader reader;
    private byte[] buffer;

    ClusterFinder(@NotNull EbmlReader reader) {
        this.reader = reader;
    }

    /**
     * Reads the timestamp of the cluster at the position, in ticks of the segment.
     *
     * @return {@link #NOT_FOUND} if there is no intact cluster. That also sorts out bytes that only look like the ID of a cluster by chance.
     */
    long readTime(long position) throws IOException {
        long end = this.reader.getEnd();
        if (position < 0 || position >= end || !this.reader.readElement(position, end) || this.reader.getId() != ElementIds.CLUSTER) return NOT_FOUND;
        long child = this.reader.getDataPosition();
        if (this.reader.getDataSize() != EbmlReader.UNKNOWN_SIZE) end = Math.min(end, this.reader.getDataEnd());
        // The timestamp nearly always comes first, but it doesn't have to
        while (this.reader.readChild(child, end) && (ElementIds.isClusterChild(this.reader.getId()) || !ElementIds.isKnown(this.reader.getId()))) {
            if (this.reader.getId() == ElementIds.TIMESTAMP) {
                long time = (this.reader.getDataSize() > 8) ? NOT_FOUND : this.reader.readUnsigned(0);
                return (time < 0 || time > MAX_TIME) ? NOT_FOUND : time;
            }
            child = this.reader.getDataEnd();
        }
        return NOT_FOUND;
    }

    /**
     * Returns where the cluster at the position ends, or {@link #NOT_FOUND} if it doesn't tell its size.
     */
    long readEnd(long position) throws IOException {
        if (!this.reader.readElement(position, this.reader.getEnd()) || this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) return NOT_FOUND;
        return this.reader.getDataEnd();
    }

    /**
     * Returns the position of the first intact cluster that starts in the given range, or {@link #NOT_FOUND}.
     */
    long findFirst(long from, long to) throws IOException {
        byte[] buffer = this.getBuffer();
        // File position of the start of the buffer, and how many bytes there are left over from the part before
        long position = from;
        int length = 0;
        int scanSize = MIN_SCAN_SIZE;
        while (true) {
            long left = Math.min(to, this.reader.getEnd()) - position;
            if (left <= 0) return NOT_FOUND;
            int count = this.reader.readSome(position + length, buffer, length, (int) Math.min(scanSize, left + ID_OVERLAP) - length);
            if (count <= 0) return NOT_FOUND;
            scanSize = Math.min(buffer.length, scanSize * 2);
            length += count;
            int i = 0;
            while (i < length - ID_OVERLAP) {
                // All bytes of the ID (1F 43 B6 75) are different. So the byte where its last one would be tells how far away the next possible position is.
                switch (buffer[i + ID_OVERLAP]) {
                    case 0x75 -> {
                        if (isClusterId(buffer, i) && this.readTime(position + i) != NOT_FOUND) return position + i;
                        i += 4;
                    }
                    case (byte) 0xB6 -> i++;
                    case 0x43 -> i += 2;
                    case 0x1F -> i += 3;
                    default -> i += 4;
                }
            }
            length -= i;
            System.arraycopy(buffer, i, buffer, 0, length);
            position += i;
        }
    }

    private static boolean isClusterId(byte[] data, int offset) {
        return data[offset] == 0x1F && data[offset + 1] == 0x43 && data[offset + 2] == (byte) 0xB6 && data[offset + 3] == 0x75;
    }

    /**
     * Returns the position of the last intact cluster that starts in the given range, or {@link #NOT_FOUND}.
     */
    long findLast(long from, long to) throws IOException {
        byte[] buffer = this.getBuffer();
        long end = to;
        while (end > from) {
            long start = Math.max(from, end - SCAN_SIZE);
            int length = this.reader.read(start, buffer, 0, (int) (end - start) + ID_OVERLAP);
            for (int i = length - ID_OVERLAP - 1; i >= 0; i--) {
                if (isClusterId(buffer, i) && this.readTime(start + i) != NOT_FOUND) return start + i;
            }
            end = start;
        }
        return NOT_FOUND;
    }

    private byte[] getBuffer() {
        if (this.buffer == null) this.buffer = new byte[SCAN_SIZE + ID_OVERLAP];
        return this.buffer;
    }

}
