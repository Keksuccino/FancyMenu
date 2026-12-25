package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Reads EBML elements (RFC 8794) at any position of a {@link ByteSource}. {@link #readElement(long, long)} reads the ID and the size of an element, the other methods
 * then read its value.
 */
final class EbmlReader {

    static final long UNKNOWN_SIZE = -1;

    /** 4 bytes for the ID and 8 bytes for the size. */
    static final int MAX_HEADER_SIZE = 12;
    private static final int MAX_STRING_SIZE = 128;
    /** Without a known file size, arrays start with this size and only grow while there really is data for them. */
    private static final int UNCHECKED_ARRAY_SIZE = 1024 * 1024;

    private final ByteSource source;
    private final byte[] scratch = new byte[MAX_HEADER_SIZE];
    private long limit = Long.MAX_VALUE;
    private int id;
    private long dataPosition;
    private long dataSize;

    EbmlReader(@NotNull ByteSource source) {
        this.source = source;
    }

    /**
     * Nothing behind this position belongs to the video.
     */
    void setLimit(long limit) {
        this.limit = limit;
    }

    /**
     * End of the video data, or {@link Long#MAX_VALUE} as long as nobody knows it.
     */
    long getEnd() throws IOException {
        long size = this.source.size();
        return (size < 0) ? this.limit : Math.min(size, this.limit);
    }

    /**
     * Up to which position everything can get read without waiting, starting at the given position. That's {@link #getEnd()} if nothing is missing.
     */
    long getAvailableEnd(long position) throws IOException {
        long available = this.source.available(position);
        long end = this.getEnd();
        return (available >= end - position) ? end : position + available;
    }

    /**
     * Reads the ID and the size of the element at the position. The element itself can be larger than the space up to the end.
     *
     * @return FALSE if there is no valid element header.
     */
    boolean readElement(long position, long end) throws IOException {
        int length = this.read(position, this.scratch, 0, (int) Math.min(MAX_HEADER_SIZE, end - position));
        if (length < 2) return false;
        int idLength = vintLength(this.scratch[0]);
        if (idLength > 4 || idLength >= length) return false;
        int sizeLength = vintLength(this.scratch[idLength]);
        if (sizeLength > 8 || idLength + sizeLength > length) return false;
        int id = 0;
        for (int i = 0; i < idLength; i++) {
            id = (id << 8) | (this.scratch[i] & 0xFF);
        }
        long size = readVint(this.scratch, idLength, sizeLength);
        this.id = id;
        this.dataPosition = position + idLength + sizeLength;
        this.dataSize = (size == (1L << (7 * sizeLength)) - 1) ? UNKNOWN_SIZE : size;
        return true;
    }

    /**
     * Like {@link #readElement(long, long)}, but the element also has to have a known size and to fit completely in front of the end.
     */
    boolean readChild(long position, long end) throws IOException {
        return position < end && this.readElement(position, end) && this.dataSize != UNKNOWN_SIZE && this.dataSize <= end - this.dataPosition;
    }

    int getId() {
        return this.id;
    }

    long getDataPosition() {
        return this.dataPosition;
    }

    /**
     * Size of the value of the element, or {@link #UNKNOWN_SIZE}.
     */
    long getDataSize() {
        return this.dataSize;
    }

    /**
     * End of the element. Only for elements with a known size.
     */
    long getDataEnd() {
        return this.dataPosition + this.dataSize;
    }

    /**
     * Reads the value of the element as unsigned integer. Empty and broken values result in the default value. Values above 63 bits get negative.
     */
    long readUnsigned(long defaultValue) throws IOException {
        if (this.dataSize < 1 || this.dataSize > 8) return defaultValue;
        int length = (int) this.dataSize;
        if (this.read(this.dataPosition, this.scratch, 0, length) < length) return defaultValue;
        long value = 0;
        for (int i = 0; i < length; i++) {
            value = (value << 8) | (this.scratch[i] & 0xFF);
        }
        return value;
    }

    /**
     * Like {@link #readUnsigned(long)}, but values outside of the range also result in the default value.
     */
    long readUnsigned(long defaultValue, long min, long max) throws IOException {
        long value = this.readUnsigned(defaultValue);
        return (value < min || value > max) ? defaultValue : value;
    }

    long readSigned() throws IOException {
        long value = this.readUnsigned(0);
        int unusedBits = 64 - 8 * (int) Math.max(1, Math.min(8, this.dataSize));
        return (value << unusedBits) >> unusedBits;
    }

    double readFloat(double defaultValue) throws IOException {
        if (this.dataSize == 4) return Float.intBitsToFloat((int) this.readUnsigned(Float.floatToRawIntBits((float) defaultValue)));
        if (this.dataSize == 8) return Double.longBitsToDouble(this.readUnsigned(Double.doubleToRawLongBits(defaultValue)));
        return defaultValue;
    }

    /**
     * Reads the value of the element as text, without padding zeros and unprintable characters. Very long texts get cut off.
     */
    @NotNull
    String readString() throws IOException {
        byte[] data = this.readBytes(this.dataPosition, (int) Math.min(MAX_STRING_SIZE, this.dataSize));
        return (data == null) ? "" : new String(data, StandardCharsets.US_ASCII).replaceAll("[^ -~]", "").trim();
    }

    /**
     * Reads bytes into a new array of exactly that size.
     *
     * @return NULL if the video ends before.
     */
    byte @Nullable [] readBytes(long position, int size) throws IOException {
        long end = this.getEnd();
        if (size > end - position) return null;
        byte[] data = new byte[(end == Long.MAX_VALUE) ? Math.min(size, UNCHECKED_ARRAY_SIZE) : size];
        int length = 0;
        while (true) {
            length += this.read(position + length, data, length, data.length - length);
            if (length < data.length) return null;
            if (length == size) return data;
            data = Arrays.copyOf(data, (int) Math.min(size, data.length * 2L));
        }
    }

    /**
     * Fills the array as far as possible.
     *
     * @return How many bytes got read. Less than the length only at the end of the video.
     */
    int read(long position, byte[] target, int offset, int length) throws IOException {
        int total = 0;
        while (total < length) {
            int count = this.source.read(position + total, target, offset + total, length - total);
            if (count <= 0) break;
            total += count;
        }
        return total;
    }

    /**
     * Reads only as much as the source has at once. Returns 0 or less at the end of the video.
     */
    int readSome(long position, byte[] target, int offset, int length) throws IOException {
        return this.source.read(position, target, offset, length);
    }

    /**
     * Length of the variable size integer that starts with this byte: 1 to 8, or 9 if it's invalid.
     */
    static int vintLength(byte firstByte) {
        return Integer.numberOfLeadingZeros(firstByte & 0xFF) - 23;
    }

    /**
     * Value of a variable size integer without its length marker.
     */
    static long readVint(byte[] data, int offset, int length) {
        long value = data[offset] & (0xFF >> length);
        for (int i = 1; i < length; i++) {
            value = (value << 8) | (data[offset + i] & 0xFF);
        }
        return value;
    }

}
