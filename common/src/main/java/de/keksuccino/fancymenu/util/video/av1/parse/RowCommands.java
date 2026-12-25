package de.keksuccino.fancymenu.util.video.av1.parse;

import java.util.Arrays;

/**
 * Everything the parser found in one row of superblocks of one tile, as a stream of ints that the reconstruction reads. See {@link BlockCommands} for its format.<br>
 * The parser fills it on one thread, and other threads only read it after the parser finished the row. They get reused for other rows afterwards.
 */
public final class RowCommands {

    private static final int INITIAL_CAPACITY = 1 << 14;

    /** The ints of all blocks of the row, in decoding order. Always use the current array, it gets replaced when it's too small. */
    public int[] data = new int[INITIAL_CAPACITY];
    /** How many ints of {@link #data} are used. */
    public int size;
    /** For every superblock of the tile row the index of its first int in {@link #data}. One more entry than superblocks, so the next entry is always the end. */
    public int[] superblockStarts = new int[64];
    /**
     * For every superblock and reference frame, how many luma rows of the reference frame have to be finished before the superblock can get reconstructed (0 for none),
     * at {@code superblock * 8 + reference frame}.
     */
    public int[] requiredRows = new int[64 * 8];

    /**
     * Prepares the object for a new row.
     */
    public void start(int superblocks) {
        this.size = 0;
        if (this.superblockStarts.length <= superblocks) {
            this.superblockStarts = new int[superblocks + 1];
            this.requiredRows = new int[superblocks * 8];
        }
        Arrays.fill(this.requiredRows, 0);
    }

    /**
     * Makes sure that {@code count} more ints fit into {@link #data} and returns the array.
     */
    public int[] ensure(int count) {
        if ((this.data.length - this.size) < count) this.data = Arrays.copyOf(this.data, Math.max(this.data.length * 2, this.size + count));
        return this.data;
    }

}
