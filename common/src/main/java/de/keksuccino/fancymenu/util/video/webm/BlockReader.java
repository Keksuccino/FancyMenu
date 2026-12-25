package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Goes through the blocks of the played tracks, one after the other in the order of the file, without reading their data. The hierarchy of the elements doesn't matter
 * for that: a cluster just sets the time for all blocks behind it. So clusters with an unknown size need no special care. After broken data it goes on at the next
 * cluster.<br>
 * When a read fails, {@link #next()} can get called again and tries the same block again.
 */
final class BlockReader {

    static final int LACING_NONE = 0;

    private static final int MAX_BLOCK_HEADER_SIZE = 11;
    /** Several times as much as an uncompressed 1440p picture. */
    private static final int MAX_FRAME_DATA_SIZE = 32 * 1024 * 1024;
    private static final int LACING_MASK = 0x06;
    private static final int KEY_FRAME_FLAG = 0x80;
    private static final int MAX_UNKNOWN_ELEMENTS = 4;

    private final EbmlReader reader;
    private final ClusterFinder clusters;
    private final TrackEntry video;
    @Nullable
    private final TrackEntry audio;
    private final byte[] header = new byte[MAX_BLOCK_HEADER_SIZE];

    /** Position of the next element. */
    private long position;
    /** End of the current cluster, or {@link Long#MAX_VALUE} if it's unknown or already behind us. */
    private long clusterEnd = Long.MAX_VALUE;
    private long clusterPosition;
    private long clusterTime;

    // The current block
    private long blockPosition;
    private TrackEntry track;
    private long time;
    private long duration;
    private long discardPaddingNanos;
    private boolean keyFrame;
    private int lacing;
    private long dataPosition;
    private int dataSize;

    BlockReader(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, @NotNull TrackSelection tracks) {
        this.reader = reader;
        this.clusters = clusters;
        this.video = tracks.video();
        this.audio = tracks.audio();
    }

    void moveTo(long clusterPosition) {
        this.position = clusterPosition;
        this.clusterEnd = Long.MAX_VALUE;
    }

    /**
     * Moves on to the next block of the played tracks.
     *
     * @return FALSE at the end of the video.
     */
    boolean next() throws IOException {
        while (true) {
            long position = this.position;
            long end = this.reader.getEnd();
            if (position >= end) return false;
            if (position >= this.clusterEnd) this.clusterEnd = Long.MAX_VALUE;
            end = Math.min(end, this.clusterEnd);
            if (!this.reader.readElement(position, end)) {
                if (!this.skipBrokenData(position)) return false;
                continue;
            }
            int id = this.reader.getId();
            if (id == ElementIds.CLUSTER) {
                if (!this.enterCluster(position) && !this.skipBrokenData(position)) return false;
                continue;
            }
            // Another file is stored behind this one
            if (id == ElementIds.EBML || id == ElementIds.SEGMENT) return false;
            long size = this.reader.getDataSize();
            long data = this.reader.getDataPosition();
            long next = data + size;
            if (size == EbmlReader.UNKNOWN_SIZE || next > end || (!ElementIds.isKnown(id) && !this.leadsToKnownElement(next, end))) {
                if (!this.skipBrokenData(position)) return false;
                continue;
            }
            boolean found = (id == ElementIds.SIMPLE_BLOCK) ? this.readSimpleBlock(data, size) : (id == ElementIds.BLOCK_GROUP && this.readBlockGroup(data, next));
            this.position = next;
            if (found) {
                this.blockPosition = position;
                return true;
            }
        }
    }

    private boolean enterCluster(long position) throws IOException {
        long data = this.reader.getDataPosition();
        long end = (this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) ? Long.MAX_VALUE : this.reader.getDataEnd();
        long time = this.clusters.readTime(position);
        if (time == ClusterFinder.NOT_FOUND) return false;
        this.clusterPosition = position;
        this.clusterTime = time;
        this.clusterEnd = end;
        this.position = data;
        return true;
    }

    /**
     * Goes to the next cluster behind the position. Without one, the video ends here.
     */
    private boolean skipBrokenData(long position) throws IOException {
        long cluster = this.clusters.findFirst(position + 1, Long.MAX_VALUE);
        this.moveTo((cluster == ClusterFinder.NOT_FOUND) ? Long.MAX_VALUE : cluster);
        return cluster != ClusterFinder.NOT_FOUND;
    }

    /**
     * Broken data often looks like an unknown element. Skipping it like one could skip a large part of the video, so there has to be something known behind it.
     */
    private boolean leadsToKnownElement(long position, long end) throws IOException {
        for (int i = 0; i < MAX_UNKNOWN_ELEMENTS; i++) {
            if (position == end) return true;
            if (!this.reader.readElement(position, end)) return false;
            if (ElementIds.isKnown(this.reader.getId())) return true;
            if (this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE || this.reader.getDataEnd() > end) return false;
            position = this.reader.getDataEnd();
        }
        return false;
    }

    private boolean readSimpleBlock(long data, long size) throws IOException {
        if (!this.readBlockHeader(data, size)) return false;
        this.keyFrame = (this.header[EbmlReader.vintLength(this.header[0]) + 2] & KEY_FRAME_FLAG) != 0;
        this.duration = 0;
        this.discardPaddingNanos = 0;
        return true;
    }

    /**
     * Groups that aren't complete get left out, because nobody knows if their block is a key frame.
     */
    private boolean readBlockGroup(long position, long end) throws IOException {
        boolean found = false;
        boolean keyFrame = true;
        long duration = 0;
        long discardPaddingNanos = 0;
        long child = position;
        while (this.reader.readChild(child, end)) {
            child = this.reader.getDataEnd();
            switch (this.reader.getId()) {
                case ElementIds.BLOCK -> found = this.readBlockHeader(this.reader.getDataPosition(), this.reader.getDataSize());
                case ElementIds.BLOCK_DURATION -> duration = this.reader.readUnsigned(0, 0, Integer.MAX_VALUE);
                case ElementIds.REFERENCE_BLOCK -> keyFrame = false;
                case ElementIds.DISCARD_PADDING -> discardPaddingNanos = this.reader.readSigned();
                default -> {}
            }
        }
        this.keyFrame = keyFrame;
        this.duration = duration;
        this.discardPaddingNanos = discardPaddingNanos;
        return found && child == end;
    }

    /**
     * Reads the start of a block (RFC 9559, section 10): the track number, the time relative to the cluster and the flags.
     *
     * @return FALSE if the block is broken or belongs to another track.
     */
    private boolean readBlockHeader(long data, long size) throws IOException {
        int length = this.reader.read(data, this.header, 0, (int) Math.min(MAX_BLOCK_HEADER_SIZE, size));
        if (length == 0) return false;
        int numberLength = EbmlReader.vintLength(this.header[0]);
        int headerSize = numberLength + 3;
        if (headerSize > length || size - headerSize > MAX_FRAME_DATA_SIZE) return false;
        long number = EbmlReader.readVint(this.header, 0, numberLength);
        if (number == this.video.number) {
            this.track = this.video;
        } else if (this.audio != null && number == this.audio.number) {
            this.track = this.audio;
        } else {
            return false;
        }
        this.time = this.clusterTime + (short) (((this.header[numberLength] & 0xFF) << 8) | (this.header[numberLength + 1] & 0xFF));
        this.lacing = this.header[numberLength + 2] & LACING_MASK;
        this.dataPosition = data + headerSize;
        this.dataSize = (int) size - headerSize;
        return true;
    }

    /**
     * Reads the data of the current block. Returns NULL if the video ends in the middle of it.
     */
    byte @Nullable [] readData() throws IOException {
        return this.reader.readBytes(this.dataPosition, this.dataSize);
    }

    @NotNull
    TrackEntry getTrack() {
        return this.track;
    }

    boolean isVideo() {
        return this.track == this.video;
    }

    /**
     * Position of the element that contains the current block.
     */
    long getBlockPosition() {
        return this.blockPosition;
    }

    /**
     * Position of the cluster that contains the current block.
     */
    long getClusterPosition() {
        return this.clusterPosition;
    }

    /**
     * Timestamp of the current block, in ticks of the segment.
     */
    long getTime() {
        return this.time;
    }

    /**
     * Duration of the current block in ticks of the segment, or 0 if the block doesn't have it.
     */
    long getDuration() {
        return this.duration;
    }

    long getDiscardPaddingNanos() {
        return this.discardPaddingNanos;
    }

    boolean isKeyFrame() {
        return this.keyFrame;
    }

    /**
     * How several frames are stored in the current block, see {@link FrameLacing}.
     */
    int getLacing() {
        return this.lacing;
    }

}
