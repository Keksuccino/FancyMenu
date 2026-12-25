package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * A residue configuration of the setup header (section 8 of the specification). The residue is the fine detail of the spectrum. Not thread-safe, because it owns its
 * scratch memory.
 */
final class Residue {

    private static final int PASSES = 8;

    private final int type;
    private final int begin;
    private final int end;
    private final int partitionSize;
    private final int classifications;
    private final Codebook classbook;
    /** The codebook of every classification and pass, null if the pass has nothing for the classification. */
    private final Codebook[] codebooks;
    /** Number of passes that read something. */
    private final int passes;
    /** The classification of every partition of every vector. */
    private final byte[][] partitionClasses;
    /** The interleaved vector of type 2, empty if it isn't needed. */
    private final float[] interleaved;
    private final float[][] interleavedVectors;

    /**
     * Reads the configuration (section 8.6.1).
     *
     * @param maxLength Half of the largest block size.
     */
    Residue(@NotNull BitReader reader, @NotNull Codebook @NotNull [] allCodebooks, int channels, int maxLength) throws VideoFormatException {
        this.type = reader.require(16);
        if (this.type > 2) throw BitReader.broken("residue has an unknown type");
        this.begin = reader.require(24);
        this.end = reader.require(24);
        this.partitionSize = reader.require(24) + 1;
        this.classifications = reader.require(6) + 1;
        int classbook = reader.require(8);
        if (classbook >= allCodebooks.length) throw BitReader.broken("residue uses an invalid codebook");
        this.classbook = allCodebooks[classbook];
        long combinations = 1L;
        for (int i = 0; (i < this.classbook.dimensions) && (this.classifications > 1); i++) {
            combinations *= this.classifications;
            if (combinations > this.classbook.entries) throw BitReader.broken("residue has too many classifications for its codebook");
        }

        int[] cascades = new int[this.classifications];
        for (int i = 0; i < cascades.length; i++) {
            cascades[i] = reader.require(3);
            if (reader.requireFlag()) cascades[i] |= reader.require(5) << 3;
        }
        this.codebooks = new Codebook[this.classifications * PASSES];
        int passes = 1;
        for (int i = 0; i < cascades.length; i++) {
            for (int pass = 0; pass < PASSES; pass++) {
                if (((cascades[i] >> pass) & 1) == 0) continue;
                int number = reader.require(8);
                if ((number >= allCodebooks.length) || !allCodebooks[number].hasVectors()) throw BitReader.broken("residue uses an invalid codebook");
                this.codebooks[(i * PASSES) + pass] = allCodebooks[number];
                passes = Math.max(passes, pass + 1);
            }
        }
        this.passes = passes;

        boolean interleave = this.type == 2;
        this.interleaved = new float[interleave ? (channels * maxLength) : 0];
        this.interleavedVectors = new float[][] { this.interleaved };
        this.partitionClasses = new byte[interleave ? 1 : channels][this.countPartitions(interleave ? this.interleaved.length : maxLength)];
    }

    /**
     * Reads the residue vectors of one submap and adds them to vectors full of zeros (section 8.6.2). When the packet ends early, everything up to that point is used.
     *
     * @param unused Which vectors aren't in the packet ("do not decode"). They can still get values with type 2.
     * @param count Number of vectors.
     * @param length Length of the vectors, half of the block size.
     */
    void decode(@NotNull BitReader reader, float @NotNull [] @NotNull [] vectors, boolean @NotNull [] unused, int count, int length) {
        if (this.type != 2) {
            this.decodePartitions(reader, vectors, unused, count, length);
            return;
        }
        boolean allUnused = true;
        for (int i = 0; i < count; i++) allUnused &= unused[i];
        if (allUnused) return;
        // Section 8.6.5: all vectors are coded as a single one
        int interleavedLength = count * length;
        Arrays.fill(this.interleaved, 0, interleavedLength, 0.0F);
        this.decodePartitions(reader, this.interleavedVectors, null, 1, interleavedLength);
        for (int i = 0; i < count; i++) deinterleave(this.interleaved, i, count, vectors[i], length);
    }

    private static void deinterleave(float @NotNull [] interleaved, int offset, int step, float @NotNull [] vector, int length) {
        for (int i = 0; i < length; i++) vector[i] = interleaved[(i * step) + offset];
    }

    private int countPartitions(int length) {
        return Math.max(Math.min(this.end, length) - Math.min(this.begin, length), 0) / this.partitionSize;
    }

    private void decodePartitions(@NotNull BitReader reader, float @NotNull [] @NotNull [] vectors, boolean @Nullable [] unused, int count, int length) {
        int partitions = this.countPartitions(length);
        int groupSize = this.classbook.dimensions;
        for (int pass = 0; pass < this.passes; pass++) {
            for (int group = 0; group < partitions; group += groupSize) {
                int groupEnd = Math.min(group + groupSize, partitions);
                if (pass == 0) {
                    for (int i = 0; i < count; i++) {
                        if (((unused == null) || !unused[i]) && !this.readClasses(reader, this.partitionClasses[i], group, groupEnd)) return;
                    }
                }
                for (int partition = group; partition < groupEnd; partition++) {
                    int offset = this.begin + (partition * this.partitionSize);
                    for (int i = 0; i < count; i++) {
                        if ((unused != null) && unused[i]) continue;
                        Codebook codebook = this.codebooks[(this.partitionClasses[i][partition] * PASSES) + pass];
                        if ((codebook != null) && !this.decodePartition(reader, codebook, vectors[i], offset)) return;
                    }
                }
            }
        }
    }

    /**
     * Reads the classifications of a group of partitions, which are the digits of one number.
     */
    private boolean readClasses(@NotNull BitReader reader, byte @NotNull [] classes, int group, int groupEnd) {
        int number = this.classbook.readScalar(reader);
        if (number < 0) return false;
        for (int partition = (group + this.classbook.dimensions) - 1; partition >= group; partition--) {
            if (partition < groupEnd) classes[partition] = (byte) (number % this.classifications);
            number /= this.classifications;
        }
        return true;
    }

    private boolean decodePartition(@NotNull BitReader reader, @NotNull Codebook codebook, float @NotNull [] vector, int offset) {
        if (this.type == 0) return codebook.addInterleavedVectors(reader, vector, offset, this.partitionSize / codebook.dimensions);
        return codebook.addVectors(reader, vector, offset, offset + this.partitionSize);
    }

}
