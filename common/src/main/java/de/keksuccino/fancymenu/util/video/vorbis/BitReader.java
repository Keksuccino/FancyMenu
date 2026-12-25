package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;

/**
 * Reads the bits of a packet, the lowest bit of every byte first (section 2 of the specification).<br><br>
 *
 * Packets may end anywhere, that's no error in Vorbis. Reads over the end return garbage and set {@link #isExhausted()}, which stays set until the next
 * {@link #start(byte[], int, int)}, like the specification wants it.
 */
final class BitReader {

    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);

    private byte[] data;
    private int position;
    private int end;
    /** The next bits, the lowest one comes first. Only the lowest {@link #count} bits count, but the bits above them are already correct or zero. */
    long bits;
    /** How many bits are left in {@link #bits}. It's negative as soon as something got read over the end of the packet. */
    int count;

    void start(byte @NotNull [] data, int offset, int size) {
        this.data = data;
        this.position = offset;
        this.end = offset + size;
        this.bits = 0L;
        this.count = 0;
    }

    /**
     * Makes sure that at least 56 bits are buffered, or everything that is left of the packet. Must only be called with less than 56 buffered bits.
     */
    void refill() {
        if (this.position <= (this.end - 8)) {
            // The bits that don't fit completely get read again by the next refill, which puts the same values to the same place
            this.bits |= (long) LONGS.get(this.data, this.position) << this.count;
            this.position += (63 - this.count) >>> 3;
            this.count |= 56;
        } else {
            while ((this.position < this.end) && (this.count <= 56)) {
                this.bits |= (this.data[this.position++] & 0xFFL) << this.count;
                this.count += 8;
            }
        }
    }

    /**
     * Reads an unsigned number with 0 to 32 bits.
     */
    int read(int bitCount) {
        if (this.count < bitCount) this.refill();
        int value = (int) (this.bits & ((1L << bitCount) - 1L));
        this.bits >>>= bitCount;
        this.count -= bitCount;
        return value;
    }

    /**
     * Same as {@link #read(int)}, but for headers, where the end of the packet is an error.
     */
    int require(int bitCount) throws VideoFormatException {
        int value = this.read(bitCount);
        if (this.isExhausted()) throw broken("header ends too early");
        return value;
    }

    boolean requireFlag() throws VideoFormatException {
        return this.require(1) != 0;
    }

    /**
     * Throws an exception if there are less bits left. Has to be called before memory gets allocated for things the header only claims to have.
     */
    void requireBitsLeft(long bitCount) throws VideoFormatException {
        if ((this.count + (8L * (this.end - this.position))) < bitCount) throw broken("header ends too early");
    }

    /**
     * Ends the packet here, for data that can't be decoded.
     */
    void exhaust() {
        this.position = this.end;
        this.bits = 0L;
        this.count = -1;
    }

    boolean isExhausted() {
        return this.count < 0;
    }

    /**
     * Number of bits needed to store the value (section 9.2.1 of the specification).
     */
    static int ilog(int value) {
        return (value <= 0) ? 0 : (32 - Integer.numberOfLeadingZeros(value));
    }

    @NotNull
    static VideoFormatException broken(@NotNull String what) {
        return new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "Vorbis " + what);
    }

}
