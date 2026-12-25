package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Splits blocks that contain several frames (RFC 9559, section 10.3).
 */
final class FrameLacing {

    private static final int XIPH = 0x02;
    private static final int FIXED_SIZE = 0x04;

    private FrameLacing() {
    }

    /**
     * Returns the start of every frame in the data of the block, and the end of the last one as last value, or NULL if the block is broken.
     */
    static int @Nullable [] split(byte @NotNull [] data, int lacing) {
        if (data.length == 0) return null;
        int frames = (data[0] & 0xFF) + 1;
        int[] offsets = new int[frames + 1];
        int position = switch (lacing) {
            case XIPH -> readXiphSizes(data, offsets, frames);
            case FIXED_SIZE -> setFixedSizes(data, offsets, frames);
            default -> readEbmlSizes(data, offsets, frames);
        };
        if (position < 0) return null;
        // Up to here, the offsets contain the size of every frame except for the last one, which uses the rest of the block
        for (int i = 0; i < frames - 1; i++) {
            int size = offsets[i];
            offsets[i] = position;
            if (size > data.length - position) return null;
            position += size;
        }
        offsets[frames - 1] = position;
        offsets[frames] = data.length;
        return offsets;
    }

    /**
     * Every size is the sum of its bytes, and the first byte that isn't 255 ends it.
     */
    private static int readXiphSizes(byte[] data, int[] sizes, int frames) {
        int position = 1;
        for (int i = 0; i < frames - 1; i++) {
            int value;
            do {
                if (position >= data.length) return -1;
                value = data[position++] & 0xFF;
                sizes[i] += value;
            } while (value == 255);
        }
        return position;
    }

    private static int setFixedSizes(byte[] data, int[] sizes, int frames) {
        if ((data.length - 1) % frames != 0) return -1;
        for (int i = 0; i < frames - 1; i++) {
            sizes[i] = (data.length - 1) / frames;
        }
        return 1;
    }

    /**
     * The first size is a normal variable size integer, the others are differences to the size before. Differences are stored with an offset that makes them positive.
     */
    private static int readEbmlSizes(byte[] data, int[] sizes, int frames) {
        int position = 1;
        long size = 0;
        for (int i = 0; i < frames - 1; i++) {
            if (position >= data.length) return -1;
            int length = EbmlReader.vintLength(data[position]);
            if (length > 8 || length > data.length - position) return -1;
            long value = EbmlReader.readVint(data, position, length);
            size = (i == 0) ? value : size + value - ((1L << (7 * length - 1)) - 1);
            if (size < 0 || size > data.length) return -1;
            sizes[i] = (int) size;
            position += length;
        }
        return position;
    }

}
