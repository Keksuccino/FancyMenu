package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Finds key frames and the end of the video. It has its own {@link BlockReader}, so the playback position doesn't change, also when a search gets aborted by a failed
 * read. Unfinished downloads only get read as far as needed.
 */
final class SegmentSearch {

    /** Going through the blocks is as fast as jumping around if the searched part of the file is smaller than this. */
    private static final int MIN_SEARCH_SIZE = 1024 * 1024;
    /** Up to this size, going from cluster to cluster is faster than jumping into the middle, because finding a cluster there means to read a large part of another one. */
    private static final int MAX_CLUSTER_WALK_SIZE = 16 * 1024 * 1024;
    /** Looking at a cluster at the end of an unfinished download would have to wait for the rest of its header. */
    private static final int DOWNLOAD_MARGIN = 1024;
    private static final long NANOS_PER_SECOND = 1_000_000_000L;
    private static final long MAX_STEP = 1L << 60;

    private final EbmlReader reader;
    private final ClusterFinder clusters;
    private final Segment segment;
    private final BlockReader blocks;
    @Nullable
    private CueTable cues;
    private boolean startSearched;
    /** The first key frame of the video, or its first frame if it has no key frames at all. */
    @Nullable
    private KeyFrame first;
    private boolean hasKeyFrames;

    SegmentSearch(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters, @NotNull Segment segment) {
        this.reader = reader;
        this.clusters = clusters;
        this.segment = segment;
        this.blocks = new BlockReader(reader, clusters, segment.getTracks());
    }

    /**
     * Finds the last key frame of the video at or before the time, or its first one if there is none before. Returns NULL if there are no video frames at all.
     */
    @Nullable
    KeyFrame findKeyFrame(long time) throws IOException {
        this.searchStart();
        if (this.first == null || !this.hasKeyFrames || time <= this.first.time()) return this.first;
        long firstCluster = this.segment.getFirstCluster();
        long from = firstCluster;
        long to = Long.MAX_VALUE;
        CueTable cues = this.getCues();
        if (cues != null) {
            int cue = cues.find(time);
            if (cue >= 0 && this.clusters.readTime(cues.getCluster(cue)) != ClusterFinder.NOT_FOUND) from = Math.max(from, cues.getCluster(cue));
            if (cue + 1 < cues.size()) to = cues.getCluster(cue + 1);
        }
        KeyFrame keyFrame = this.search(from, to, time);
        // Wrong cues
        if (keyFrame == null && from != firstCluster) keyFrame = this.search(firstCluster, Long.MAX_VALUE, time);
        return (keyFrame != null && keyFrame.block() != this.first.block()) ? keyFrame : this.first;
    }

    private void searchStart() throws IOException {
        if (this.startSearched) return;
        KeyFrame firstFrame = null;
        this.blocks.moveTo(this.segment.getFirstCluster());
        while (!this.hasKeyFrames && this.blocks.next()) {
            if (!this.blocks.isVideo()) continue;
            this.hasKeyFrames = this.blocks.isKeyFrame();
            // Going to the start of the video always means the first cluster, because there can be a cluster with only audio in front of the key frame
            if (firstFrame == null || this.hasKeyFrames) firstFrame = new KeyFrame(this.segment.getFirstCluster(), this.blocks.getBlockPosition(), this.blocks.getTime());
        }
        this.first = firstFrame;
        this.startSearched = true;
    }

    /**
     * Cues are often at the end of the file, so they can't get used as long as the end isn't downloaded. Seeking works without them too.
     */
    @Nullable
    private CueTable getCues() throws IOException {
        long position = this.segment.getCuesPosition();
        if (this.cues != null || position < 0) return this.cues;
        long end = this.reader.getEnd();
        long availableEnd = this.reader.getAvailableEnd(position);
        if (availableEnd < end) {
            if (availableEnd - position < EbmlReader.MAX_HEADER_SIZE || !this.reader.readElement(position, end)) return null;
            if (this.reader.getDataSize() != EbmlReader.UNKNOWN_SIZE && this.reader.getDataEnd() > availableEnd) return null;
        }
        this.cues = CueTable.read(this.reader, this.segment, position);
        return this.cues;
    }

    /**
     * Searches the last key frame at or before the time.
     *
     * @param from A cluster.
     * @param to From here on, all clusters should be behind the time. Only helps to find the right one faster.
     */
    @Nullable
    private KeyFrame search(long from, long to, long time) throws IOException {
        long availableEnd = this.reader.getAvailableEnd(from);
        if (availableEnd < this.reader.getEnd()) availableEnd -= DOWNLOAD_MARGIN;
        long searchEnd = Math.min(to, availableEnd);
        long searchedFrom = Long.MAX_VALUE;
        long clusterTime = time;
        long step = Math.max(1, this.segment.toTicks(NANOS_PER_SECOND));
        while (true) {
            long cluster = this.findCluster(from, Math.min(searchEnd, searchedFrom), clusterTime);
            KeyFrame keyFrame = this.findLastKeyFrame(cluster, searchedFrom, time);
            if (keyFrame != null || cluster <= from) return keyFrame;
            // Not every cluster has a key frame, so go back in steps that get larger and larger
            searchedFrom = cluster;
            clusterTime = this.clusters.readTime(cluster) - step;
            step = Math.min(step * 2, MAX_STEP);
        }
    }

    /**
     * Returns a cluster at or before the time that is close to it, or the start of the range if there is none.
     */
    private long findCluster(long from, long to, long time) throws IOException {
        // Without a known end, there is no middle
        if (to == Long.MAX_VALUE) return from;
        while (to - from > MIN_SEARCH_SIZE) {
            long next = (to - from <= MAX_CLUSTER_WALK_SIZE) ? this.clusters.readEnd(from) : ClusterFinder.NOT_FOUND;
            if (next >= to) return from;
            long nextTime = (next != ClusterFinder.NOT_FOUND) ? this.clusters.readTime(next) : ClusterFinder.NOT_FOUND;
            if (nextTime != ClusterFinder.NOT_FOUND) {
                if (nextTime > time) return from;
                from = next;
                continue;
            }
            long middle = (from + to) >>> 1;
            long cluster = this.clusters.findFirst(middle, to);
            if (cluster == ClusterFinder.NOT_FOUND || this.clusters.readTime(cluster) > time) {
                to = middle;
            } else {
                from = cluster;
            }
        }
        return from;
    }

    /**
     * Goes through the blocks from a cluster on until the time or the end position is reached. AV1 frames are stored in the order they get shown.
     */
    @Nullable
    private KeyFrame findLastKeyFrame(long cluster, long end, long time) throws IOException {
        KeyFrame keyFrame = null;
        this.blocks.moveTo(cluster);
        while (this.blocks.next() && this.blocks.getBlockPosition() < end) {
            if (!this.blocks.isVideo()) continue;
            if (this.blocks.getTime() > time) break;
            if (this.blocks.isKeyFrame()) keyFrame = new KeyFrame(this.blocks.getClusterPosition(), this.blocks.getBlockPosition(), this.blocks.getTime());
        }
        return keyFrame;
    }

    /**
     * Finds out where the last blocks of the video end.
     *
     * @return The time in nanoseconds, or -1 as long as the video isn't completely downloaded, or if it has no blocks.
     */
    long findEnd() throws IOException {
        long firstCluster = this.segment.getFirstCluster();
        long end = this.reader.getEnd();
        if (end == Long.MAX_VALUE || this.reader.getAvailableEnd(firstCluster) < end) return -1;
        long step = 0;
        while (end > firstCluster) {
            long cluster = this.clusters.findLast(firstCluster, Math.max(firstCluster + 1, end - step));
            if (cluster == ClusterFinder.NOT_FOUND) return -1;
            long time = this.findEnd(cluster, end);
            if (time >= 0) return time;
            // Normally the last cluster has blocks. Broken files can have thousands without any, so go back in steps that get larger and larger
            end = cluster;
            step = Math.max(MIN_SEARCH_SIZE, step * 2);
        }
        return -1;
    }

    private long findEnd(long cluster, long end) throws IOException {
        long result = -1;
        long lastVideoTime = -1;
        this.blocks.moveTo(cluster);
        while (this.blocks.next() && this.blocks.getBlockPosition() < end) {
            long time = this.segment.toNanos(this.blocks.getTime());
            long duration = this.segment.toNanos(this.blocks.getDuration());
            if (duration == 0) duration = this.blocks.getTrack().defaultDurationNanos;
            if (this.blocks.isVideo()) {
                // The last frame should be visible as long as the one before
                if (duration == 0 && lastVideoTime >= 0) duration = Math.max(0, time - lastVideoTime);
                lastVideoTime = time;
            } else {
                time -= this.blocks.getTrack().codecDelayNanos;
            }
            result = Math.max(result, time + duration);
        }
        return result;
    }

    /**
     * @param cluster Position of the cluster to start reading at.
     * @param block Position of the element with the key frame.
     * @param time In ticks of the segment.
     */
    record KeyFrame(long cluster, long block, long time) {
    }

}
