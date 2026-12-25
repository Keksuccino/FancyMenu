package de.keksuccino.fancymenu.util.video.av1.parse;

import de.keksuccino.fancymenu.util.video.av1.entropy.Cdfs;
import de.keksuccino.fancymenu.util.video.av1.entropy.RangeDecoder;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Reads the segment ids of blocks (sections 5.11.8, 5.11.9, 5.11.19 and 5.11.21 of the specification) and stores them in the segmentation map of the picture. Only used while
 * segmentation is enabled. If the frame doesn't update the map, the map of the picture doesn't get touched.
 */
final class SegmentIdParser {

    private final RangeDecoder decoder;
    private final Block block;

    private int miRows;
    private int miCols;
    private int lastActiveId;
    private boolean updateMap;
    private boolean temporalUpdate;
    private boolean preSkip;
    private byte[] ids;
    private byte @Nullable [] previousIds;
    // AboveSegPredContext and LeftSegPredContext
    private byte[] abovePredicted = new byte[0];
    private final byte[] leftPredicted = new byte[32];

    SegmentIdParser(@NotNull RangeDecoder decoder, @NotNull Block block) {
        this.decoder = decoder;
        this.block = block;
    }

    void startTile(@NotNull DecodingFrame frame, int miColStart, int miColEnd) {
        FrameHeader header = frame.header;
        this.miRows = header.miRows;
        this.miCols = header.miCols;
        this.lastActiveId = header.lastActiveSegId;
        this.updateMap = header.segmentationUpdateMap;
        this.temporalUpdate = header.segmentationTemporalUpdate;
        this.preSkip = header.segIdPreSkip;
        this.ids = frame.picture.segmentIds;
        this.previousIds = frame.previousSegmentIds;
        if (this.temporalUpdate) {
            if (this.abovePredicted.length < (header.miCols + 32)) this.abovePredicted = new byte[header.miCols + 32];
            Arrays.fill(this.abovePredicted, miColStart, miColEnd, (byte) 0);
        }
    }

    void startSuperblockRow() {
        Arrays.fill(this.leftPredicted, (byte) 0);
    }

    /** intra_segment_id. */
    void readIntra() {
        this.read();
        this.store();
    }

    /** inter_segment_id( 1 ), before skip gets read. */
    void readInterBeforeSkip() {
        if (!this.updateMap) {
            this.block.segmentId = this.predict();
        } else if (this.preSkip) {
            this.readInter();
        } else {
            this.block.segmentId = 0;
        }
    }

    /** inter_segment_id( 0 ), after skip got read. */
    void readInterAfterSkip() {
        // Without an update of the map the result would be the same as before skip
        if (this.preSkip || !this.updateMap) return;
        if (this.block.skip) {
            if (this.temporalUpdate) this.setPredicted(0);
            this.read();
            this.store();
        } else {
            this.readInter();
        }
    }

    private void readInter() {
        Block block = this.block;
        boolean predicted = false;
        if (this.temporalUpdate) {
            int context = this.leftPredicted[block.miRow & 31] + this.abovePredicted[block.miCol];
            predicted = this.decoder.bool(Cdfs.SEGMENT_ID_PREDICTED + (context * Cdfs.SEGMENT_ID_PREDICTED_SIZE));
            this.setPredicted(predicted ? 1 : 0);
        }
        if (predicted) {
            block.segmentId = this.predict();
        } else {
            this.read();
        }
        this.store();
    }

    private void setPredicted(int predicted) {
        BlockContexts.fill(this.abovePredicted, this.block.miCol, this.block.width4, predicted);
        BlockContexts.fill(this.leftPredicted, this.block.miRow & 31, this.block.height4, predicted);
    }

    /** get_segment_id: the smallest id that the previous segmentation map has inside of the block. */
    private int predict() {
        byte[] previous = this.previousIds;
        if (previous == null) return 0;
        Block block = this.block;
        int width = Math.min(this.miCols - block.miCol, block.width4);
        int height = Math.min(this.miRows - block.miRow, block.height4);
        int id = 7;
        for (int y = 0; y < height; y++) {
            int row = ((block.miRow + y) * this.miCols) + block.miCol;
            for (int i = row; i < row + width; i++) {
                id = Math.min(id, previous[i]);
            }
        }
        return id;
    }

    /** read_segment_id. */
    private void read() {
        Block block = this.block;
        int position = (block.miRow * this.miCols) + block.miCol;
        int above = block.availU ? this.ids[position - this.miCols] : -1;
        int left = block.availL ? this.ids[position - 1] : -1;
        int aboveLeft = (block.availU && block.availL) ? this.ids[position - this.miCols - 1] : -1;
        int prediction;
        if (above == -1) {
            prediction = Math.max(left, 0);
        } else if (left == -1) {
            prediction = above;
        } else {
            prediction = (aboveLeft == above) ? above : left;
        }
        if (block.skip) {
            block.segmentId = prediction;
            return;
        }
        int context = 0;
        if (aboveLeft >= 0) {
            if ((aboveLeft == above) && (aboveLeft == left)) {
                context = 2;
            } else if ((aboveLeft == above) || (aboveLeft == left) || (above == left)) {
                context = 1;
            }
        }
        int difference = this.decoder.symbol(Cdfs.SEGMENT_ID + (context * Cdfs.SEGMENT_ID_SIZE), 8);
        // Broken streams can have values that aren't allowed
        block.segmentId = Math.max(0, Math.min(this.lastActiveId, negDeinterleave(difference, prediction, this.lastActiveId + 1)));
    }

    private static int negDeinterleave(int difference, int reference, int max) {
        if (reference == 0) return difference;
        if (reference >= (max - 1)) return max - difference - 1;
        int near = (2 * reference < max) ? (2 * reference) : (2 * (max - reference - 1));
        if (difference <= near) return ((difference & 1) != 0) ? (reference + ((difference + 1) >> 1)) : (reference - (difference >> 1));
        return (2 * reference < max) ? difference : (max - (difference + 1));
    }

    private void store() {
        Block block = this.block;
        int width = Math.min(this.miCols - block.miCol, block.width4);
        int height = Math.min(this.miRows - block.miRow, block.height4);
        int position = (block.miRow * this.miCols) + block.miCol;
        for (int y = 0; y < height; y++) {
            BlockContexts.fill(this.ids, position, width, block.segmentId);
            position += this.miCols;
        }
    }

}
