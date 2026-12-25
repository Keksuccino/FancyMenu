package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * The Cues of the video track (RFC 9559, section 5.1.5): at which time which cluster starts to matter. Cues are only a hint for finding a cluster fast, so it doesn't
 * matter if some of them are missing.
 */
final class CueTable {

    private final long videoTrack;
    private long[] times = new long[64];
    private long[] clusters = new long[64];
    private int size;

    private CueTable(long videoTrack) {
        this.videoTrack = videoTrack;
    }

    /**
     * Reads the Cues element at the position. The table is empty if there is none.
     */
    @NotNull
    static CueTable read(@NotNull EbmlReader reader, @NotNull Segment segment, long position) throws IOException {
        CueTable table = new CueTable(segment.getTracks().video().number);
        long end = reader.getEnd();
        if (!reader.readElement(position, end) || reader.getId() != ElementIds.CUES || reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) return table;
        end = Math.min(end, reader.getDataEnd());
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() == ElementIds.CUE_POINT) table.readCuePoint(reader, segment, reader.getDataPosition(), next);
        }
        return table;
    }

    private void readCuePoint(EbmlReader reader, Segment segment, long position, long end) throws IOException {
        long time = -1;
        long cluster = -1;
        long next;
        for (long child = position; reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() == ElementIds.CUE_TIME) {
                time = reader.readUnsigned(0);
            } else if (reader.getId() == ElementIds.CUE_TRACK_POSITIONS) {
                long track = 0;
                long trackCluster = -1;
                for (long value = reader.getDataPosition(); reader.readChild(value, next); value = reader.getDataEnd()) {
                    if (reader.getId() == ElementIds.CUE_TRACK) track = reader.readUnsigned(0);
                    if (reader.getId() == ElementIds.CUE_CLUSTER_POSITION) trackCluster = segment.toFilePosition(reader.readUnsigned(-1));
                }
                // Cues of audio tracks point to clusters without a key frame of the video
                if (track == this.videoTrack) cluster = trackCluster;
            }
        }
        // Cues in the wrong order get left out, so the table is always sorted
        if (time < 0 || cluster < 0 || (this.size > 0 && time <= this.times[this.size - 1])) return;
        if (this.size == this.times.length) {
            this.times = Arrays.copyOf(this.times, this.size * 2);
            this.clusters = Arrays.copyOf(this.clusters, this.size * 2);
        }
        this.times[this.size] = time;
        this.clusters[this.size++] = cluster;
    }

    /**
     * Index of the last cue at or before the time, or -1.
     */
    int find(long time) {
        int index = Arrays.binarySearch(this.times, 0, this.size, time);
        return (index >= 0) ? index : -index - 2;
    }

    int size() {
        return this.size;
    }

    /**
     * Position in the file where the cluster of the cue should be.
     */
    long getCluster(int index) {
        return this.clusters[index];
    }

}
