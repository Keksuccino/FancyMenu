package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Floor type 1, straight lines on a dB scale (section 7 of the specification).
 */
final class Floor1 extends Floor {

    private static final int MAX_POINTS = 65;
    private static final int[] RANGES = { 256, 128, 86, 64 };
    /** floor1_inverse_dB_table (section 10.1): 256 steps for 140 dB. */
    private static final float[] INVERSE_DB = new float[256];

    static {
        for (int i = 0; i < INVERSE_DB.length; i++) INVERSE_DB[i] = (float) Math.exp((i - 255) * (140.0D / 256.0D) * DECIBEL);
    }

    private final PartitionClass[] partitions;
    private final int multiplier;
    /** Position of every point in the curve, in the order of the packet. */
    private final int[] x;
    /** The next points to the left and to the right of every point, only looking at the points before it. */
    private final int[] lowNeighbors;
    private final int[] highNeighbors;
    /** The numbers of the points from left to right. */
    private final int[] sorted;
    private final int[] y;
    private final boolean[] visible;

    /**
     * Reads the configuration (section 7.2.2).
     */
    Floor1(@NotNull BitReader reader, @NotNull Codebook @NotNull [] codebooks) throws VideoFormatException {
        this.partitions = new PartitionClass[reader.require(5)];
        int[] classNumbers = new int[this.partitions.length];
        int classCount = 0;
        for (int i = 0; i < classNumbers.length; i++) {
            classNumbers[i] = reader.require(4);
            classCount = Math.max(classCount, classNumbers[i] + 1);
        }
        PartitionClass[] classes = new PartitionClass[classCount];
        for (int i = 0; i < classCount; i++) classes[i] = PartitionClass.read(reader, codebooks);
        this.multiplier = reader.require(2) + 1;
        int rangeBits = reader.require(4);

        int points = 2;
        for (int i = 0; i < classNumbers.length; i++) {
            this.partitions[i] = classes[classNumbers[i]];
            points += this.partitions[i].dimensions;
        }
        if (points > MAX_POINTS) throw BitReader.broken("floor 1 has too many points");
        this.x = new int[points];
        this.x[1] = 1 << rangeBits;
        for (int i = 2; i < points; i++) this.x[i] = reader.require(rangeBits);

        this.lowNeighbors = new int[points];
        this.highNeighbors = new int[points];
        this.sorted = new int[points];
        for (int i = 0; i < points; i++) {
            int low = 0;
            int high = 1;
            int rank = 0;
            for (int j = 0; j < points; j++) {
                if (this.x[j] < this.x[i]) rank++;
                if ((j != i) && (this.x[j] == this.x[i])) throw BitReader.broken("floor 1 has two points at the same position");
                if (j >= i) continue;
                if ((this.x[j] < this.x[i]) && (this.x[j] > this.x[low])) low = j;
                if ((this.x[j] > this.x[i]) && (this.x[j] < this.x[high])) high = j;
            }
            this.lowNeighbors[i] = low;
            this.highNeighbors[i] = high;
            this.sorted[rank] = i;
        }
        this.y = new int[points];
        this.visible = new boolean[points];
    }

    @Override
    boolean decode(@NotNull BitReader reader, float @NotNull [] curve, int length) {
        if (!this.readDifferences(reader)) return false;
        this.calculatePoints();
        this.drawCurve(curve, length);
        return true;
    }

    /**
     * Section 7.2.3.
     */
    private boolean readDifferences(@NotNull BitReader reader) {
        if (reader.read(1) == 0) return false;
        int[] y = this.y;
        int firstBits = BitReader.ilog(RANGES[this.multiplier - 1] - 1);
        y[0] = reader.read(firstBits);
        y[1] = reader.read(firstBits);
        if (reader.isExhausted()) return false;
        int point = 2;
        for (PartitionClass partition : this.partitions) {
            int subclasses = 0;
            if (partition.masterbook != null) {
                subclasses = partition.masterbook.readScalar(reader);
                if (subclasses < 0) return false;
            }
            for (int end = point + partition.dimensions; point < end; point++) {
                Codebook codebook = partition.codebooks[subclasses & (partition.codebooks.length - 1)];
                subclasses >>>= partition.subclassBits;
                y[point] = (codebook != null) ? codebook.readScalar(reader) : 0;
                if (y[point] < 0) return false;
            }
        }
        return true;
    }

    /**
     * Step 1 of section 7.2.4: replaces the differences with the height of the points.
     */
    private void calculatePoints() {
        int[] x = this.x;
        int[] y = this.y;
        boolean[] visible = this.visible;
        int range = RANGES[this.multiplier - 1];
        visible[0] = true;
        visible[1] = true;
        for (int i = 2; i < y.length; i++) {
            int low = this.lowNeighbors[i];
            int high = this.highNeighbors[i];
            // render_point (section 9.2.6)
            int offset = (Math.abs(y[high] - y[low]) * (x[i] - x[low])) / (x[high] - x[low]);
            int predicted = (y[high] < y[low]) ? (y[low] - offset) : (y[low] + offset);
            int difference = y[i];
            visible[i] = difference != 0;
            if (difference == 0) {
                y[i] = predicted;
                continue;
            }
            visible[low] = true;
            visible[high] = true;
            int highRoom = range - predicted;
            int lowRoom = predicted;
            if (difference >= (2 * Math.min(highRoom, lowRoom))) {
                y[i] = (highRoom > lowRoom) ? ((difference - lowRoom) + predicted) : (((predicted - difference) + highRoom) - 1);
            } else {
                y[i] = ((difference & 1) != 0) ? (predicted - ((difference + 1) / 2)) : (predicted + (difference / 2));
            }
        }
        for (int i = 0; i < y.length; i++) y[i] = Math.max(0, Math.min(range - 1, y[i]));
    }

    /**
     * Step 2 of section 7.2.4.
     */
    private void drawCurve(float @NotNull [] curve, int length) {
        int lastX = 0;
        int lastY = this.y[0] * this.multiplier;
        for (int i = 1; (i < this.sorted.length) && (lastX < length); i++) {
            int point = this.sorted[i];
            if (!this.visible[point]) continue;
            int nextX = this.x[point];
            int nextY = this.y[point] * this.multiplier;
            drawLine(curve, lastX, lastY, nextX, nextY, Math.min(nextX, length));
            lastX = nextX;
            lastY = nextY;
        }
        if (lastX < length) Arrays.fill(curve, lastX, length, INVERSE_DB[lastY]);
    }

    /**
     * render_line (section 9.2.7) with the table lookup of the last step. Draws from x0 to end - 1.
     */
    private static void drawLine(float @NotNull [] curve, int x0, int y0, int x1, int y1, int end) {
        // The specification rounds every y towards y0. With 32 fractional bits, a step that's rounded up and a start right below the next number for falling lines, the
        // upper half has exactly the same result, as long as (end - x0) * (x1 - x0) is below 2^32. It's never above 2^27.
        int width = x1 - x0;
        long step = (((long) Math.abs(y1 - y0) << 32) + (width - 1)) / width;
        long y = (long) y0 << 32;
        if (y1 < y0) {
            step = -step;
            y += 0xFFFFFFFFL;
        }
        for (int x = x0; x < end; x++) {
            curve[x] = INVERSE_DB[(int) (y >> 32)];
            y += step;
        }
    }

    /**
     * How the points of a partition are coded.
     *
     * @param codebooks The codebook of every subclass, null means that the difference is 0.
     */
    private record PartitionClass(int dimensions, int subclassBits, @Nullable Codebook masterbook, @Nullable Codebook @NotNull [] codebooks) {

        @NotNull
        private static PartitionClass read(@NotNull BitReader reader, @NotNull Codebook @NotNull [] allCodebooks) throws VideoFormatException {
            int dimensions = reader.require(3) + 1;
            int subclassBits = reader.require(2);
            Codebook masterbook = (subclassBits != 0) ? readCodebook(reader.require(8), allCodebooks) : null;
            Codebook[] codebooks = new Codebook[1 << subclassBits];
            for (int i = 0; i < codebooks.length; i++) {
                int number = reader.require(8) - 1;
                if (number >= 0) codebooks[i] = readCodebook(number, allCodebooks);
            }
            return new PartitionClass(dimensions, subclassBits, masterbook, codebooks);
        }

        @NotNull
        private static Codebook readCodebook(int number, @NotNull Codebook @NotNull [] allCodebooks) throws VideoFormatException {
            if (number >= allCodebooks.length) throw BitReader.broken("floor 1 uses an invalid codebook");
            return allCodebooks[number];
        }

    }

}
