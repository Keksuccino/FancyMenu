package de.keksuccino.fancymenu.util.video.webm;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.webm.WebmPacket.TrackType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.IOException;
import java.util.ArrayDeque;

/**
 * Reads the packets of the video and audio track of a WebM or Matroska file (RFC 9559). The file never gets loaded completely, only packet by packet.<br>
 * Broken parts of a file get skipped, and a file that is cut off just ends earlier. So after opening, exceptions only mean that the source couldn't get read.<br>
 * A demuxer has to be used by one thread at a time. Only {@link #close()} can get called by any thread, also to abort a waiting read. When a read of the source fails or
 * gets aborted without closing it, the demuxer stays usable: the packet can get read again, and a failed {@link #seek(long)} doesn't change the position.
 */
public final class WebmDemuxer implements Closeable {

    private final ByteSource source;
    private final Segment segment;
    private final SegmentSearch search;
    private final BlockReader blocks;
    private final WebmVideoTrack videoTrack;
    @Nullable
    private final WebmAudioTrack audioTrack;
    /** The rest of a block with several packets. */
    private final ArrayDeque<WebmPacket> packets = new ArrayDeque<>();
    /** If the data of the current block still has to get read. */
    private boolean blockReady;
    /** Video frames in front of this position get skipped after a seek, because they belong to the key frame before. */
    private long firstVideoBlock;
    /** The only track that gets read, or NULL for both. */
    @Nullable
    private TrackType onlyTrack;
    private long durationNanos;

    /**
     * Opens a video. Only reads the start of the file.
     *
     * @param source Gets closed together with the demuxer, and also if opening fails.
     * @throws VideoFormatException If the video can't get played. Audio that can't get played is no reason for that, see {@link #getAudioProblem()}.
     */
    public WebmDemuxer(@NotNull ByteSource source) throws IOException {
        this.source = source;
        try {
            EbmlReader reader = new EbmlReader(source);
            ClusterFinder clusters = new ClusterFinder(reader);
            this.segment = new Segment(reader, clusters);
            this.search = new SegmentSearch(reader, clusters, this.segment);
            TrackSelection tracks = this.segment.getTracks();
            this.blocks = new BlockReader(reader, clusters, tracks);
            this.blocks.moveTo(this.segment.getFirstCluster());
            this.videoTrack = tracks.video().toVideoTrack(reader);
            this.audioTrack = (tracks.audio() != null) ? tracks.audio().toAudioTrack(reader) : null;
            this.durationNanos = this.segment.getDurationNanos();
        } catch (Throwable ex) {
            try {
                source.close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }

    @NotNull
    public WebmVideoTrack getVideoTrack() {
        return this.videoTrack;
    }

    /**
     * Returns NULL if the video has no audio, or none that can get played.
     */
    @Nullable
    public WebmAudioTrack getAudioTrack() {
        return this.audioTrack;
    }

    /**
     * Tells why the video has no {@link #getAudioTrack()} even though the file contains audio, for example because it uses another codec. The video can still get played
     * without sound. Returns NULL if everything is fine.
     */
    @Nullable
    public VideoFormatException getAudioProblem() {
        return this.segment.getTracks().audioProblem();
    }

    /**
     * Returns the duration of the video, or -1 if the header of the file doesn't contain it. {@link #findDurationNanos()} can help then.
     */
    public long getDurationNanos() {
        return this.durationNanos;
    }

    /**
     * Like {@link #getDurationNanos()}, but if the duration isn't known, it gets searched at the end of the file. Returns -1 as long as the source doesn't have the whole
     * file. Doesn't change the position.
     */
    public long findDurationNanos() throws IOException {
        if (this.durationNanos < 0) this.durationNanos = this.search.findEnd();
        return this.durationNanos;
    }

    /**
     * Lets {@link #readPacket()} only return packets of one track from now on. The data of the other track doesn't get read then.
     *
     * @param track NULL for both tracks, which is the default.
     */
    public void setTrack(@Nullable TrackType track) {
        this.onlyTrack = track;
        this.packets.removeIf(packet -> !this.isTrackRead(packet.track()));
    }

    private boolean isTrackRead(TrackType track) {
        return this.onlyTrack == null || this.onlyTrack == track;
    }

    /**
     * Reads the next packet in the order of the file.
     *
     * @return NULL at the end of the video.
     */
    @Nullable
    public WebmPacket readPacket() throws IOException {
        while (true) {
            if (!this.packets.isEmpty()) return this.packets.poll();
            if (!this.blockReady && !this.blocks.next()) return null;
            this.blockReady = true;
            if (this.isTrackRead(this.getBlockTrack()) && (!this.blocks.isVideo() || this.blocks.getBlockPosition() >= this.firstVideoBlock)) {
                byte[] data = this.blocks.readData();
                if (data == null) return null;
                this.addPackets(data);
            }
            this.blockReady = false;
        }
    }

    private TrackType getBlockTrack() {
        return this.blocks.isVideo() ? TrackType.VIDEO : TrackType.AUDIO;
    }

    private void addPackets(byte[] data) {
        long time = this.segment.toNanos(this.blocks.getTime()) - (this.blocks.isVideo() ? 0 : this.blocks.getTrack().codecDelayNanos);
        long duration = this.segment.toNanos(this.blocks.getDuration());
        if (this.blocks.getLacing() == BlockReader.LACING_NONE) {
            this.addPacket(data, 0, data.length, time, duration, this.blocks.getDiscardPaddingNanos());
            return;
        }
        int[] offsets = FrameLacing.split(data, this.blocks.getLacing());
        if (offsets == null) return;
        int frames = offsets.length - 1;
        long frameDuration = (this.blocks.getTrack().defaultDurationNanos > 0) ? this.blocks.getTrack().defaultDurationNanos : duration / frames;
        for (int i = 0; i < frames; i++) {
            long discardPadding = (i == frames - 1) ? this.blocks.getDiscardPaddingNanos() : 0;
            this.addPacket(data, offsets[i], offsets[i + 1] - offsets[i], time + i * frameDuration, frameDuration, discardPadding);
        }
    }

    private void addPacket(byte[] data, int offset, int size, long time, long duration, long discardPadding) {
        byte[] prefix = this.blocks.getTrack().framePrefix;
        if (prefix.length > 0) {
            data = TrackEntry.addPrefix(prefix, data, offset, size);
            offset = 0;
            size = data.length;
        }
        if (size == 0) return;
        this.packets.add(new WebmPacket(this.getBlockTrack(), time, duration, discardPadding, this.blocks.isKeyFrame(), data, offset, size));
    }

    /**
     * Returns the timestamp of the key frame that {@link #seek(long)} would go to, without changing the position.
     */
    public long findKeyFrame(long timestampNanos) throws IOException {
        SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(this.segment.toTicks(timestampNanos));
        return (keyFrame != null) ? this.segment.toNanos(keyFrame.time()) : 0;
    }

    /**
     * Goes to the last key frame of the video at or before the time, or to the first one if there is none before. The next video packet is that key frame. Audio packets
     * can start earlier. They help audio decoders that need some data before the sound is right.<br>
     * This only waits for a download if the time isn't downloaded yet.
     *
     * @return The timestamp of the key frame.
     */
    public long seek(long timestampNanos) throws IOException {
        SegmentSearch.KeyFrame keyFrame = this.search.findKeyFrame(this.segment.toTicks(timestampNanos));
        this.packets.clear();
        this.blockReady = false;
        this.blocks.moveTo((keyFrame != null) ? keyFrame.cluster() : this.segment.getFirstCluster());
        this.firstVideoBlock = (keyFrame != null) ? keyFrame.block() : 0;
        return (keyFrame != null) ? this.segment.toNanos(keyFrame.time()) : 0;
    }

    @Override
    public void close() throws IOException {
        this.source.close();
    }

}
