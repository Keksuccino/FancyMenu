package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A codebook of the setup header (section 3 of the specification). It decodes codewords to entry numbers ("scalar context"), or to the vector of values that belongs to
 * the entry ("VQ context").<br><br>
 *
 * Unused entries don't need any memory. Internally the used entries are numbered without gaps, this number is called index here.
 */
final class Codebook {

    private static final int SYNC_PATTERN = 0x564342;
    private static final int MAX_CODEWORD_LENGTH = 32;
    /** Codewords up to this length get decoded with one table access. */
    private static final int MAX_TABLE_BITS = 10;
    private static final int LENGTH_BITS = 4;

    final int entries;
    final int dimensions;
    /** Roughly how many ints and floats the codebook needs. */
    final int size;
    /**
     * The next bits of the packet are the index of the table. Values &gt;= 0 are {@code (index << LENGTH_BITS) | length of the codeword}. Values &lt; 0 are {@code ~node} for
     * codewords that are longer than the table index. {@link #tree} has the rest of them.
     */
    private final int[] table;
    /** Two children per node, for the next bit being 0 or 1. Values &gt; 0 are the next node, values &lt; 0 are {@code ~index}. */
    private final int[] tree;
    /** The entry number of every index, or null if they are the same. */
    private final int @Nullable [] entryNumbers;
    /** The values of all vectors, {@link #dimensions} per index, or null if there are none. */
    private final float @Nullable [] vectors;

    /**
     * Reads a codebook from the setup header (section 3.2.1).
     *
     * @param maxSize The codebook is broken if its {@link #size} would be larger. Headers of a few bytes can ask for gigabytes, real ones never need much.
     */
    Codebook(@NotNull BitReader reader, int maxSize) throws VideoFormatException {
        if (reader.require(24) != SYNC_PATTERN) throw BitReader.broken("codebook has no sync pattern");
        this.dimensions = reader.require(16);
        this.entries = reader.require(24);
        if ((this.dimensions == 0) || (this.entries > maxSize)) throw BitReader.broken("codebook has an invalid size");

        byte[] lengths = readCodewordLengths(reader, this.entries);
        int used = 0;
        int maxLength = 0;
        for (byte length : lengths) {
            if (length != 0) used++;
            maxLength = Math.max(maxLength, length);
        }
        int[] codewords = assignCodewords(lengths, used);

        // Codebooks with only one used entry still take one bit per codeword. Its value doesn't matter, so both table entries are the same
        this.table = new int[1 << Math.min(maxLength, MAX_TABLE_BITS)];
        int longCodewords = 0;
        for (byte length : lengths) {
            if (length > MAX_TABLE_BITS) longCodewords++;
        }
        // The codewords form a complete binary tree, so there are always less inner nodes than leaves
        this.tree = new int[2 * longCodewords];
        this.fillTable(lengths, codewords, used);

        if (used < this.entries) {
            this.entryNumbers = new int[used];
            int index = 0;
            for (int entry = 0; entry < this.entries; entry++) {
                if (lengths[entry] != 0) this.entryNumbers[index++] = entry;
            }
        } else {
            this.entryNumbers = null;
        }

        int lookupType = reader.require(4);
        if (lookupType > 2) throw BitReader.broken("codebook has an unknown lookup type");
        if (lookupType == 0) {
            this.size = this.entries;
            this.vectors = null;
        } else {
            if (((long) this.entries + ((long) used * this.dimensions)) > maxSize) throw BitReader.broken("codebook is too large");
            this.size = this.entries + (used * this.dimensions);
            this.vectors = readVectors(reader, lengths, used, this.dimensions, lookupType);
        }
    }

    /**
     * Reads the length of all codewords. Unused entries have the length 0.
     */
    private static byte @NotNull [] readCodewordLengths(@NotNull BitReader reader, int entries) throws VideoFormatException {
        if (reader.requireFlag()) {
            byte[] lengths = new byte[entries];
            int length = reader.require(5) + 1;
            for (int entry = 0; entry < entries; length++) {
                int number = reader.require(BitReader.ilog(entries - entry));
                if ((length > MAX_CODEWORD_LENGTH) || (number > (entries - entry))) throw BitReader.broken("codebook has invalid codeword lengths");
                for (int end = entry + number; entry < end; entry++) lengths[entry] = (byte) length;
            }
            return lengths;
        }
        boolean sparse = reader.requireFlag();
        reader.requireBitsLeft(sparse ? entries : (5L * entries));
        byte[] lengths = new byte[entries];
        for (int entry = 0; entry < entries; entry++) {
            if (!sparse || reader.requireFlag()) lengths[entry] = (byte) (reader.require(5) + 1);
        }
        return lengths;
    }

    /**
     * Finds the codewords of all entries: every entry gets the lowest codeword of its length that is still free ("Huffman decision tree representation" in section 3.2.1).
     *
     * @return The codewords with their first bit as the lowest bit.
     */
    private static int @NotNull [] assignCodewords(byte @NotNull [] lengths, int used) throws VideoFormatException {
        // The free part of the tree always consists of complete subtrees with different depths, and the deeper ones have lower codewords. So the lowest free codeword of a
        // length is always the start of the deepest free subtree that isn't deeper than this length. The codewords here have their first bit as the highest bit of the int.
        int[] freeSubtrees = new int[MAX_CODEWORD_LENGTH + 1];
        long freeDepths = 1L;
        int[] codewords = new int[lengths.length];
        for (int entry = 0; entry < lengths.length; entry++) {
            int length = lengths[entry];
            if (length == 0) continue;
            long depthsUpToLength = (2L << length) - 1L;
            long candidates = freeDepths & depthsUpToLength;
            if (candidates == 0L) throw BitReader.broken("codebook has too many codewords");
            int depth = 63 - Long.numberOfLeadingZeros(candidates);
            int codeword = freeSubtrees[depth];
            codewords[entry] = Integer.reverse(codeword);
            // Everything of the subtree except for the new leaf stays free, which is one smaller subtree per level
            for (int level = depth + 1; level <= length; level++) freeSubtrees[level] = codeword | (1 << (32 - level));
            freeDepths = (freeDepths ^ (1L << depth)) | (depthsUpToLength & -(2L << depth));
        }
        if (used == 1) {
            // The only incomplete tree that is allowed, if the codeword has a length of 1
            if (freeDepths != 2L) throw BitReader.broken("codebook with one entry has an invalid codeword");
        } else if ((used > 0) && (freeDepths != 0L)) {
            throw BitReader.broken("codebook has not enough codewords");
        }
        return codewords;
    }

    private void fillTable(byte @NotNull [] lengths, int @NotNull [] codewords, int used) {
        if (used == 0) {
            this.table[0] = -1;
            return;
        }
        int tableBits = Integer.numberOfTrailingZeros(this.table.length);
        int index = 0;
        int nodes = 0;
        for (int entry = 0; entry < lengths.length; entry++) {
            int length = lengths[entry];
            if (length == 0) continue;
            int codeword = codewords[entry];
            if (length <= tableBits) {
                int step = (used == 1) ? 1 : (1 << length);
                for (int i = codeword; i < this.table.length; i += step) this.table[i] = (index << LENGTH_BITS) | length;
            } else {
                int slot = codeword & (this.table.length - 1);
                if (this.table[slot] == 0) this.table[slot] = ~(nodes++);
                int node = ~this.table[slot];
                for (int bit = tableBits; bit < (length - 1); bit++) {
                    int child = (2 * node) + ((codeword >>> bit) & 1);
                    if (this.tree[child] == 0) this.tree[child] = nodes++;
                    node = this.tree[child];
                }
                this.tree[(2 * node) + ((codeword >>> (length - 1)) & 1)] = ~index;
            }
            index++;
        }
    }

    /**
     * Reads the value mapping and calculates the vectors of all used entries ("VQ lookup table vector representation" in section 3.2.1).
     */
    private static float @NotNull [] readVectors(@NotNull BitReader reader, byte @NotNull [] lengths, int used, int dimensions, int lookupType) throws VideoFormatException {
        double minimum = unpackFloat(reader.require(32));
        double delta = unpackFloat(reader.require(32));
        int valueBits = reader.require(4) + 1;
        boolean sequence = reader.requireFlag();

        boolean lattice = lookupType == 1;
        int lookupValues = lattice ? countLatticeValues(lengths.length, dimensions) : 0;
        reader.requireBitsLeft((long) valueBits * (lattice ? lookupValues : ((long) lengths.length * dimensions)));
        int[] multiplicands = new int[lookupValues];
        for (int i = 0; i < lookupValues; i++) multiplicands[i] = reader.require(valueBits);

        float[] vectors = new float[used * dimensions];
        int position = 0;
        for (int entry = 0; entry < lengths.length; entry++) {
            boolean unused = lengths[entry] == 0;
            if (unused && lattice) continue;
            double last = 0.0D;
            int divisor = 1;
            for (int i = 0; i < dimensions; i++) {
                int multiplicand;
                if (lattice) {
                    multiplicand = multiplicands[(entry / divisor) % lookupValues];
                    divisor *= lookupValues;
                } else {
                    multiplicand = reader.require(valueBits);
                    if (unused) continue;
                }
                double value = (multiplicand * delta) + minimum + last;
                if (sequence) last = value;
                vectors[position++] = (float) value;
            }
        }
        return vectors;
    }

    /**
     * float32_unpack (section 9.2.2).
     */
    private static double unpackFloat(int packed) {
        int mantissa = packed & 0x1FFFFF;
        int exponent = (packed >>> 21) & 0x3FF;
        return Math.scalb((double) ((packed < 0) ? -mantissa : mantissa), exponent - 788);
    }

    /**
     * lookup1_values (section 9.2.3): the largest number that isn't larger than {@code entries} when it's raised to the power of {@code dimensions}.
     */
    private static int countLatticeValues(int entries, int dimensions) {
        int values = 0;
        // The estimation can be off by one in both directions
        int estimation = (int) Math.pow(entries, 1.0D / dimensions);
        for (int candidate = Math.max(estimation - 1, 1); candidate <= (estimation + 1); candidate++) {
            long power = 1L;
            for (int i = 0; (i < dimensions) && (power <= entries) && (candidate > 1); i++) power *= candidate;
            if (power <= entries) values = candidate;
        }
        return values;
    }

    boolean hasVectors() {
        return this.vectors != null;
    }

    /**
     * Reads a codeword.
     *
     * @return The index of the entry, or -1 if the packet ended.
     */
    private int readIndex(@NotNull BitReader reader) {
        if (reader.count < MAX_CODEWORD_LENGTH) reader.refill();
        int[] table = this.table;
        int slot = table[(int) reader.bits & (table.length - 1)];
        if (slot < 0) return this.readLongCodeword(reader, ~slot);
        int length = slot & ((1 << LENGTH_BITS) - 1);
        reader.bits >>>= length;
        reader.count -= length;
        return (reader.count < 0) ? -1 : (slot >>> LENGTH_BITS);
    }

    private int readLongCodeword(@NotNull BitReader reader, int node) {
        int[] tree = this.tree;
        if (tree.length == 0) {
            // There are no used entries at all, so nothing can be read
            reader.exhaust();
            return -1;
        }
        int length = MAX_TABLE_BITS;
        long bits = reader.bits >>> MAX_TABLE_BITS;
        do {
            node = tree[(2 * node) + ((int) bits & 1)];
            bits >>>= 1;
            length++;
        } while (node >= 0);
        reader.bits = bits;
        reader.count -= length;
        return (reader.count < 0) ? -1 : ~node;
    }

    /**
     * Reads a codeword in scalar context.
     *
     * @return The entry number, or -1 if the packet ended.
     */
    int readScalar(@NotNull BitReader reader) {
        int index = this.readIndex(reader);
        return ((index < 0) || (this.entryNumbers == null)) ? index : this.entryNumbers[index];
    }

    /**
     * Reads vectors until the range is full, and adds their values to it one after another.
     *
     * @return False if the packet ended.
     */
    boolean addVectors(@NotNull BitReader reader, float @NotNull [] target, int from, int to) {
        float[] vectors = this.vectors;
        int dimensions = this.dimensions;
        int position = from;
        while (position < to) {
            int index = this.readIndex(reader);
            if (index < 0) return false;
            int source = index * dimensions;
            // The last vector is only cut in broken files
            int end = Math.min(position + dimensions, to);
            while (position < end) target[position++] += vectors[source++];
        }
        return true;
    }

    /**
     * Same as {@link #addVectors(BitReader, float[], int, int)}, but the values of a vector are {@code step} elements away from each other, and every vector starts one
     * element after the previous one. {@code step} is also the number of vectors.
     */
    boolean addInterleavedVectors(@NotNull BitReader reader, float @NotNull [] target, int from, int step) {
        float[] vectors = this.vectors;
        int dimensions = this.dimensions;
        for (int start = from; start < (from + step); start++) {
            int index = this.readIndex(reader);
            if (index < 0) return false;
            int source = index * dimensions;
            for (int i = 0; i < dimensions; i++) target[start + (i * step)] += vectors[source + i];
        }
        return true;
    }

}
