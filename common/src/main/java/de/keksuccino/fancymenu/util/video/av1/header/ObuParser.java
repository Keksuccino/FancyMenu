package de.keksuccino.fancymenu.util.video.av1.header;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import java.util.Objects;

/**
 * Walks through the OBUs (open bitstream units) of a temporal unit in the low overhead format, like WebM files have them (sections 5.2 and 5.3 of the specification).
 */
public final class ObuParser {

    public static final int OBU_SEQUENCE_HEADER = 1;
    public static final int OBU_TEMPORAL_DELIMITER = 2;
    public static final int OBU_FRAME_HEADER = 3;
    public static final int OBU_TILE_GROUP = 4;
    public static final int OBU_FRAME = 6;
    public static final int OBU_REDUNDANT_FRAME_HEADER = 7;

    private final byte[] data;
    private final int end;
    private int nextOffset;
    private int type;
    private int temporalId;
    private int spatialId;
    private int payloadOffset;
    private int payloadSize;

    public ObuParser(byte @NotNull [] data, int offset, int size) {
        Objects.checkFromIndexSize(offset, size, data.length);
        this.data = data;
        this.nextOffset = offset;
        this.end = offset + size;
    }

    /**
     * Goes to the next OBU that matters for decoding, which is one of the types that this class has constants for. Everything else gets skipped, also OBUs of layers that
     * don't belong to the operating point.
     *
     * @param operatingPointIdc operating_point_idc of the operating point, from the latest sequence header. It can change between two calls.
     * @return False if there are no more OBUs.
     */
    public boolean next(int operatingPointIdc) throws VideoFormatException {
        while (this.nextOffset < this.end) {
            BitReader bits = new BitReader(this.data, this.nextOffset, this.end - this.nextOffset);
            if (bits.readFlag()) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 OBU header is invalid");
            this.type = bits.readBits(4);
            boolean hasExtension = bits.readFlag();
            boolean hasSize = bits.readFlag();
            bits.readBits(1);
            this.temporalId = hasExtension ? bits.readBits(3) : 0;
            this.spatialId = hasExtension ? bits.readBits(2) : 0;
            if (hasExtension) bits.readBits(3);
            // An OBU without a size takes the rest of the data
            long size = hasSize ? bits.readLeb128() : (this.end - bits.getByteOffset());
            this.payloadOffset = bits.getByteOffset();
            if (size > this.end - this.payloadOffset) throw new VideoFormatException(VideoFormatException.Problem.BROKEN_DATA, "AV1 OBU is larger than the data");
            this.payloadSize = (int) size;
            this.nextOffset = this.payloadOffset + this.payloadSize;
            if ((this.type == OBU_SEQUENCE_HEADER) || (this.type == OBU_TEMPORAL_DELIMITER)) return true;
            boolean needed = (this.type == OBU_FRAME) || (this.type == OBU_FRAME_HEADER) || (this.type == OBU_TILE_GROUP) || (this.type == OBU_REDUNDANT_FRAME_HEADER);
            if (needed && (!hasExtension || this.isInOperatingPoint(operatingPointIdc))) return true;
        }
        return false;
    }

    private boolean isInOperatingPoint(int operatingPointIdc) {
        if (operatingPointIdc == 0) return true;
        return (((operatingPointIdc >> this.temporalId) & 1) != 0) && (((operatingPointIdc >> (this.spatialId + 8)) & 1) != 0);
    }

    /**
     * obu_type of the current OBU.
     */
    public int getType() {
        return this.type;
    }

    public int getTemporalId() {
        return this.temporalId;
    }

    public int getSpatialId() {
        return this.spatialId;
    }

    /**
     * Array index of the first byte after the OBU header.
     */
    public int getPayloadOffset() {
        return this.payloadOffset;
    }

    /**
     * Number of bytes after the OBU header.
     */
    public int getPayloadSize() {
        return this.payloadSize;
    }

}
