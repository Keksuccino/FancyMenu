package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * What CDEF needs to know about the blocks of a frame. The parser and the reconstruction fill it, several superblock rows at the same time.
 */
public final class CdefInfo {

    // Both arrays have one entry per 64x64 block. A 64x64 block always belongs to a single superblock, so threads that work on different superblocks never change the same entry.
    private byte[] indices = new byte[0];
    /** Bit {@code y * 8 + x} is set if the 8x8 block at {@code (x, y)} of the 64x64 block isn't skip. */
    private long[] coded = new long[0];
    private int miRows;
    private int miCols;
    private int columns64;
    private boolean used;

    public void prepare(@NotNull DecodingFrame frame) {
        this.used = usesCdef(frame.header);
        if (!this.used) return;
        this.miRows = frame.header.miRows;
        this.miCols = frame.header.miCols;
        this.columns64 = (this.miCols + 15) >> 4;
        int count = frame.rows64 * this.columns64;
        if (this.indices.length < count) {
            this.indices = new byte[count];
            this.coded = new long[count];
        }
        Arrays.fill(this.indices, 0, count, (byte) -1);
        Arrays.fill(this.coded, 0, count, 0L);
    }

    private static boolean usesCdef(@NotNull FrameHeader header) {
        if (!header.sequence.enableCdef || header.codedLossless || header.allowIntrabc) return false;
        int strengths = 0;
        for (int i = 0; i < (1 << header.cdefBits); i++) {
            strengths |= header.cdefYPriStrength[i] | header.cdefYSecStrength[i];
            if (header.sequence.numPlanes > 1) strengths |= header.cdefUvPriStrength[i] | header.cdefUvSecStrength[i];
        }
        return strengths != 0;
    }

    /**
     * If CDEF can change any pixel of the frame.
     */
    public boolean isUsed() {
        return this.used;
    }

    /** Sets cdef_idx of a 64x64 block. -1 means that nothing in it gets filtered, that's also the default. */
    public void setIndex(int miRow, int miCol, int index) {
        if (!this.used) return;
        this.indices[((miRow >> 4) * this.columns64) + (miCol >> 4)] = (byte) index;
    }

    /** Marks a block that isn't skip. Everything else in the frame counts as skip. The block may reach over the edge of the frame. */
    public void markCoded(int miRow, int miCol, int width4, int height4) {
        if (!this.used) return;
        // 8x8 blocks count as coded if any of their 4x4 blocks is
        int startX = miCol >> 1;
        int startY = miRow >> 1;
        int endX = (Math.min(miCol + width4, this.miCols) + 1) >> 1;
        int endY = (Math.min(miRow + height4, this.miRows) + 1) >> 1;
        for (int y = startY; y < endY; y = (y | 7) + 1) {
            int rows = Math.min(endY, (y | 7) + 1) - y;
            for (int x = startX; x < endX; x = (x | 7) + 1) {
                int columns = Math.min(endX, (x | 7) + 1) - x;
                // One row of blocks as bits in the lowest byte, repeated for all rows
                long row = ((1L << columns) - 1L) << (x & 7);
                long mask = ((row * 0x0101010101010101L) >>> (64 - (rows * 8))) << ((y & 7) * 8);
                this.coded[((y >> 3) * this.columns64) + (x >> 3)] |= mask;
            }
        }
    }

    /** cdef_idx of a 64x64 block. */
    int getIndex(int row64, int column64) {
        return this.indices[(row64 * this.columns64) + column64];
    }

    /** The 8x8 blocks of a 64x64 block that aren't skip: bit {@code y * 8 + x} for the block at {@code (x, y)}. */
    long getCoded(int row64, int column64) {
        return this.coded[(row64 * this.columns64) + column64];
    }

}
