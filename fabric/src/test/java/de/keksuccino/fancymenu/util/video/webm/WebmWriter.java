package de.keksuccino.fancymenu.util.video.webm;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.IntUnaryOperator;

/**
 * Builds small Matroska files for tests. Every method returns the bytes of one element, and files are elements inside of elements.
 */
final class WebmWriter {

    static final int VIDEO = 1;
    static final int AUDIO = 2;

    private WebmWriter() {
    }

    static byte[] element(int id, byte[]... children) {
        byte[] data = join(children);
        return join(id(id), size(data.length), data);
    }

    static byte[] unknownSizeElement(int id, byte[]... children) {
        return join(id(id), new byte[]{0x01, -1, -1, -1, -1, -1, -1, -1}, join(children));
    }

    static byte[] number(int id, long value) {
        int length = Math.max(1, (71 - Long.numberOfLeadingZeros(value)) / 8);
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) {
            data[i] = (byte) (value >>> (8 * (length - 1 - i)));
        }
        return element(id, data);
    }

    static byte[] decimal(int id, double value) {
        return element(id, ByteBuffer.allocate(8).putDouble(value).array());
    }

    static byte[] text(int id, String value) {
        return element(id, value.getBytes(StandardCharsets.US_ASCII));
    }

    static byte[] header(String docType) {
        return element(ElementIds.EBML, text(ElementIds.DOC_TYPE, docType));
    }

    static byte[] info(double durationTicks) {
        return element(ElementIds.INFO, number(ElementIds.TIMESTAMP_SCALE, 1_000_000), (durationTicks > 0) ? decimal(ElementIds.DURATION, durationTicks) : new byte[0]);
    }

    static byte[] track(int number, int type, String codecId, byte[]... more) {
        return element(ElementIds.TRACK_ENTRY, number(ElementIds.TRACK_NUMBER, number), number(0x73C5, number), number(ElementIds.TRACK_TYPE, type), text(ElementIds.CODEC_ID, codecId), join(more));
    }

    /**
     * AV1 video as track 1 and Vorbis audio as track 2.
     */
    static byte[] tracks() {
        return element(ElementIds.TRACKS,
                track(VIDEO, 1, "V_AV1", element(ElementIds.VIDEO, number(ElementIds.PIXEL_WIDTH, 64), number(ElementIds.PIXEL_HEIGHT, 36))),
                track(AUDIO, 2, "A_VORBIS", element(ElementIds.CODEC_PRIVATE, new byte[]{1, 2, 3}), element(ElementIds.AUDIO, decimal(ElementIds.SAMPLING_FREQUENCY, 48000), number(ElementIds.CHANNELS, 2))));
    }

    static byte[] cluster(long time, byte[]... blocks) {
        return element(ElementIds.CLUSTER, number(ElementIds.TIMESTAMP, time), join(blocks));
    }

    /**
     * The payload of a SimpleBlock or Block element.
     */
    static byte[] block(int track, int time, int flags, byte[] data) {
        return join(new byte[]{(byte) (0x80 | track), (byte) (time >> 8), (byte) time, (byte) flags}, data);
    }

    static byte[] simpleBlock(int track, int time, boolean keyFrame, byte[] data) {
        return element(ElementIds.SIMPLE_BLOCK, block(track, time, keyFrame ? 0x80 : 0, data));
    }

    static byte[] cue(long time, int track, long segmentPosition) {
        return element(ElementIds.CUE_POINT, number(ElementIds.CUE_TIME, time), element(ElementIds.CUE_TRACK_POSITIONS, number(ElementIds.CUE_TRACK, track), position(ElementIds.CUE_CLUSTER_POSITION, segmentPosition)));
    }

    static byte[] seekHead(int id, long segmentPosition) {
        return element(ElementIds.SEEK_HEAD, element(ElementIds.SEEK, element(ElementIds.SEEK_ID, id(id)), position(ElementIds.SEEK_POSITION, segmentPosition)));
    }

    /**
     * Always has the same size, so the positions of other elements don't depend on the value.
     */
    private static byte[] position(int id, long segmentPosition) {
        return element(id, ByteBuffer.allocate(8).putLong(segmentPosition).array());
    }

    /**
     * Bytes that are different for every seed.
     */
    static byte[] data(int size, int seed) {
        return fill(size, i -> i * 31 + seed * 7 + (seed >> 8));
    }

    private static byte[] fill(int size, IntUnaryOperator values) {
        byte[] data = new byte[size];
        for (int i = 0; i < size; i++) {
            data[i] = (byte) values.applyAsInt(i);
        }
        return data;
    }

    static byte[] join(byte[]... parts) {
        ByteArrayOutputStream result = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            result.writeBytes(part);
        }
        return result.toByteArray();
    }

    private static byte[] id(int id) {
        int length = (39 - Integer.numberOfLeadingZeros(id)) / 8;
        return fill(length, i -> id >>> (8 * (length - 1 - i)));
    }

    private static byte[] size(int size) {
        return (size < 127) ? new byte[]{(byte) (0x80 | size)} : ByteBuffer.allocate(5).put((byte) 0x08).putInt(size).array();
    }

}
