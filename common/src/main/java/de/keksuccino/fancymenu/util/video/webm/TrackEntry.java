package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * One entry of the Tracks element (RFC 9559, section 5.1.4) with everything that matters for playing the track.
 */
final class TrackEntry {

    static final int TYPE_VIDEO = 1;
    static final int TYPE_AUDIO = 2;

    private static final int MAX_CODEC_PRIVATE_SIZE = 4 * 1024 * 1024;
    private static final int MAX_FRAME_PREFIX_SIZE = 1024;
    private static final int MAX_VIDEO_SIZE = 65536;
    private static final int MAX_SAMPLE_RATE = 1_000_000;
    private static final long MAX_DURATION_NANOS = 1_000_000_000_000L;
    private static final byte[] EMPTY = new byte[0];

    long number;
    int type;
    @NotNull
    String codecId = "";
    boolean enabled = true;
    boolean preferred = true;
    boolean encrypted;
    /** If the data of the track is compressed in a way that isn't supported. */
    boolean compressed;
    /** Bytes that every frame starts with. They aren't stored in the blocks to save space. */
    byte @NotNull [] framePrefix = EMPTY;
    long defaultDurationNanos;
    long codecDelayNanos;

    private byte[] codecPrivatePrefix = EMPTY;
    private long codecPrivatePosition;
    private long codecPrivateSize;
    private long seekPreRollNanos;
    private int width;
    private int height;
    private int displayWidth;
    private int displayHeight;
    private int displayUnit;
    @NotNull
    private WebmColorInfo colorInfo = WebmColorInfo.UNKNOWN;
    private double sampleRate = 8000;
    private int channels = 1;

    static TrackEntry read(@NotNull EbmlReader reader, long position, long end) throws IOException {
        TrackEntry track = new TrackEntry();
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.TRACK_NUMBER -> track.number = reader.readUnsigned(0);
                case ElementIds.TRACK_TYPE -> track.type = (int) reader.readUnsigned(0, 0, 255);
                case ElementIds.FLAG_ENABLED -> track.enabled = reader.readUnsigned(1) != 0;
                case ElementIds.FLAG_DEFAULT -> track.preferred = reader.readUnsigned(1) != 0;
                case ElementIds.DEFAULT_DURATION -> track.defaultDurationNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.CODEC_ID -> track.codecId = reader.readString();
                case ElementIds.CODEC_PRIVATE -> {
                    track.codecPrivatePosition = reader.getDataPosition();
                    track.codecPrivateSize = reader.getDataSize();
                }
                case ElementIds.CODEC_DELAY -> track.codecDelayNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.SEEK_PRE_ROLL -> track.seekPreRollNanos = reader.readUnsigned(0, 0, MAX_DURATION_NANOS);
                case ElementIds.VIDEO -> track.readVideo(reader, reader.getDataPosition(), next);
                case ElementIds.AUDIO -> track.readAudio(reader, reader.getDataPosition(), next);
                case ElementIds.CONTENT_ENCODINGS -> track.readEncodings(reader, reader.getDataPosition(), next);
                default -> {}
            }
        }
        return track;
    }

    private void readVideo(EbmlReader reader, long position, long end) throws IOException {
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.PIXEL_WIDTH -> this.width = readVideoSize(reader);
                case ElementIds.PIXEL_HEIGHT -> this.height = readVideoSize(reader);
                case ElementIds.DISPLAY_WIDTH -> this.displayWidth = readVideoSize(reader);
                case ElementIds.DISPLAY_HEIGHT -> this.displayHeight = readVideoSize(reader);
                case ElementIds.DISPLAY_UNIT -> this.displayUnit = (int) reader.readUnsigned(0, 0, 255);
                case ElementIds.COLOUR -> this.colorInfo = readColorInfo(reader, reader.getDataPosition(), next);
                default -> {}
            }
        }
    }

    private static int readVideoSize(EbmlReader reader) throws IOException {
        return (int) reader.readUnsigned(0, 0, MAX_VIDEO_SIZE);
    }

    private static WebmColorInfo readColorInfo(EbmlReader reader, long position, long end) throws IOException {
        int primaries = WebmColorInfo.UNSPECIFIED;
        int transferCharacteristics = WebmColorInfo.UNSPECIFIED;
        int matrixCoefficients = WebmColorInfo.UNSPECIFIED;
        int range = 0;
        int bitsPerChannel = 0;
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.PRIMARIES -> primaries = (int) reader.readUnsigned(WebmColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.TRANSFER_CHARACTERISTICS -> transferCharacteristics = (int) reader.readUnsigned(WebmColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.MATRIX_COEFFICIENTS -> matrixCoefficients = (int) reader.readUnsigned(WebmColorInfo.UNSPECIFIED, 0, 255);
                case ElementIds.RANGE -> range = (int) reader.readUnsigned(0, 0, 3);
                case ElementIds.BITS_PER_CHANNEL -> bitsPerChannel = (int) reader.readUnsigned(0, 0, 255);
                default -> {}
            }
        }
        return new WebmColorInfo(primaries, transferCharacteristics, matrixCoefficients, range, bitsPerChannel);
    }

    private void readAudio(EbmlReader reader, long position, long end) throws IOException {
        for (long child = position; reader.readChild(child, end); child = reader.getDataEnd()) {
            switch (reader.getId()) {
                case ElementIds.SAMPLING_FREQUENCY -> {
                    double sampleRate = reader.readFloat(this.sampleRate);
                    if (sampleRate >= 1 && sampleRate <= MAX_SAMPLE_RATE) this.sampleRate = sampleRate;
                }
                case ElementIds.CHANNELS -> this.channels = (int) reader.readUnsigned(1, 1, 255);
                default -> {}
            }
        }
    }

    private void readEncodings(EbmlReader reader, long position, long end) throws IOException {
        int count = 0;
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() != ElementIds.CONTENT_ENCODING) continue;
            this.readEncoding(reader, reader.getDataPosition(), next);
            count++;
        }
        // Several encodings on top of each other don't exist in practice
        if (count > 1) this.compressed = true;
    }

    private void readEncoding(EbmlReader reader, long position, long end) throws IOException {
        long scope = 1;
        long algorithm = 0;
        byte[] settings = EMPTY;
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            switch (reader.getId()) {
                case ElementIds.CONTENT_ENCODING_SCOPE -> scope = reader.readUnsigned(1);
                case ElementIds.CONTENT_ENCODING_TYPE -> this.encrypted |= reader.readUnsigned(0) == 1;
                case ElementIds.CONTENT_COMPRESSION -> {
                    for (long value = reader.getDataPosition(); reader.readChild(value, next); value = reader.getDataEnd()) {
                        if (reader.getId() == ElementIds.CONTENT_COMPRESSION_ALGORITHM) {
                            algorithm = reader.readUnsigned(0);
                        } else if (reader.getId() == ElementIds.CONTENT_COMPRESSION_SETTINGS && reader.getDataSize() <= MAX_FRAME_PREFIX_SIZE) {
                            settings = reader.readBytes(reader.getDataPosition(), (int) reader.getDataSize());
                        }
                    }
                }
                default -> {}
            }
        }
        if (this.encrypted) return;
        // 3 = header stripping. The others are real compression algorithms (zlib and so on), which make no sense for video and audio.
        if (algorithm != 3 || settings == null) {
            this.compressed = true;
            return;
        }
        if ((scope & 1) != 0) this.framePrefix = settings;
        if ((scope & 2) != 0) this.codecPrivatePrefix = settings;
    }

    boolean isPlayable(@NotNull String codecId) {
        return this.codecId.equals(codecId) && this.number > 0 && !this.encrypted && !this.compressed;
    }

    @NotNull
    WebmVideoTrack toVideoTrack(@NotNull EbmlReader reader) throws IOException {
        int displayWidth = this.width;
        int displayHeight = this.height;
        if (this.displayWidth > 0 && this.displayHeight > 0) {
            if (this.displayUnit == 0) {
                displayWidth = this.displayWidth;
                displayHeight = this.displayHeight;
            } else if (this.height > 0) {
                // All other units (centimeters, inches, aspect ratio) only say something about the aspect ratio here
                displayWidth = (int) Math.max(1, Math.min(MAX_VIDEO_SIZE, Math.round((double) this.height * this.displayWidth / this.displayHeight)));
            }
        }
        return new WebmVideoTrack(this.number, this.codecId, this.readCodecPrivate(reader), this.width, this.height, displayWidth, displayHeight, this.defaultDurationNanos, this.colorInfo);
    }

    @NotNull
    WebmAudioTrack toAudioTrack(@NotNull EbmlReader reader) throws IOException {
        return new WebmAudioTrack(this.number, this.codecId, this.readCodecPrivate(reader), this.sampleRate, this.channels, this.codecDelayNanos, this.seekPreRollNanos);
    }

    private byte[] readCodecPrivate(EbmlReader reader) throws IOException {
        if (this.codecPrivateSize > MAX_CODEC_PRIVATE_SIZE) return EMPTY;
        byte[] data = reader.readBytes(this.codecPrivatePosition, (int) this.codecPrivateSize);
        return (data == null) ? EMPTY : addPrefix(this.codecPrivatePrefix, data, 0, data.length);
    }

    /**
     * Returns a new array with the prefix in front of the data, or the data array itself if the prefix is empty and the data fills the array.
     */
    static byte @NotNull [] addPrefix(byte @NotNull [] prefix, byte @NotNull [] data, int offset, int size) {
        if (prefix.length == 0 && size == data.length) return data;
        byte[] result = Arrays.copyOf(prefix, prefix.length + size);
        System.arraycopy(data, offset, result, prefix.length, size);
        return result;
    }

}
