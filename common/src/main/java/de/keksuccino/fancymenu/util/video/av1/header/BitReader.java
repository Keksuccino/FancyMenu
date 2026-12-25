package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * Reads the bits of headers, with the descriptors of section 4.10 of the specification. Reading over the end throws a {@link VideoFormatException}.
 */
public final class BitReader {

    private final byte[] data;
    /** Positions are in bits from the start of the array. They don't fit into an int for large arrays. */
    private final long end;
    private long position;

    public BitReader(byte @NotNull [] data, int offset, int size) {
        Objects.checkFromIndexSize(offset, size, data.length);
        this.data = data;
        this.position = offset * 8L;
        this.end = this.position + (size * 8L);
    }

    /**
     * get_position of the specification: the position of the next bit, counted from the start of the array.
     */
    public long getPosition() {
        return this.position;
    }

    /**
     * Array index of the next byte. Only valid at the start of a byte, see {@link #alignToByte()}.
     */
    public int getByteOffset() {
        return (int) (this.position >> 3);
    }

    /**
     * byte_alignment of the specification: goes to the start of the next byte, if the position isn't at the start of a byte already.
     */
    public void alignToByte() {
        this.position = (this.position + 7) & ~7L;
    }

    /**
     * f(n): an unsigned number with 0 to 32 bits. A number with 32 bits comes as the int with the same bits.
     */
    public int readBits(int count) throws VideoFormatException {
        if (count > this.end - this.position) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 header ends too early");
        int value = 0;
        while (count > 0) {
            int bitsLeft = 8 - (int) (this.position & 7);
            int taken = Math.min(bitsLeft, count);
            int bits = (this.data[(int) (this.position >> 3)] >> (bitsLeft - taken)) & ((1 << taken) - 1);
            value = (value << taken) | bits;
            this.position += taken;
            count -= taken;
        }
        return value;
    }

    /**
     * f(1) as boolean.
     */
    public boolean readFlag() throws VideoFormatException {
        return this.readBits(1) != 0;
    }

    /**
     * su(n): a signed number with 1 to 32 bits.
     */
    public int readSigned(int count) throws VideoFormatException {
        int shift = 32 - count;
        return (this.readBits(count) << shift) >> shift;
    }

    /**
     * ns(n): a number from 0 to {@code values - 1}.
     */
    public int readNonSymmetric(int values) throws VideoFormatException {
        int w = 32 - Integer.numberOfLeadingZeros(values);
        int m = (1 << w) - values;
        int v = this.readBits(w - 1);
        if (v < m) return v;
        return (v << 1) - m + this.readBits(1);
    }

    /**
     * le(n): an unsigned number with 1 to 4 bytes, the lowest byte comes first.
     */
    public long readLittleEndian(int bytes) throws VideoFormatException {
        long value = 0;
        for (int i = 0; i < bytes; i++) {
            value |= (long) this.readBits(8) << (i * 8);
        }
        return value;
    }

    /**
     * leb128(): an unsigned number with up to 32 bits and a variable number of bytes, the lowest 7 bits come first.
     */
    public long readLeb128() throws VideoFormatException {
        long value = 0;
        for (int i = 0; i < 8; i++) {
            int next = this.readBits(8);
            value |= (long) (next & 0x7F) << (i * 7);
            if ((next & 0x80) == 0) {
                if (value > 0xFFFFFFFFL) break;
                return value;
            }
        }
        throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 leb128 number is too large");
    }

    /**
     * uvlc(): an unsigned number with up to 32 bits and a variable number of bits.
     */
    public long readUvlc() throws VideoFormatException {
        int leadingZeros = 0;
        while (!this.readFlag()) {
            if (++leadingZeros > 32) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 uvlc number is too large");
        }
        if (leadingZeros == 32) return 0xFFFFFFFFL;
        return this.readBits(leadingZeros) + (1L << leadingZeros) - 1;
    }

}
