package de.keksuccino.fancymenu.util.video.webm;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Everything of the file that is needed before playback starts: the EBML header, and the Info and Tracks elements of the segment. Only the start of the file gets read,
 * so a video can start to play while the rest of it still gets downloaded. The only exception are files that have their tracks at the end.
 */
final class Segment {

    private static final int NOT_FOUND = -1;
    private static final long DEFAULT_TIMESTAMP_SCALE = 1_000_000;
    private static final long MAX_TIMESTAMP_SCALE = 1_000_000_000_000L;
    /** About 73 years. Larger times only exist in broken files. The limit makes calculations with times safe from overflows. */
    private static final long MAX_NANOS = Long.MAX_VALUE / 4;

    private final EbmlReader reader;
    private final ClusterFinder clusters;
    /** Positions inside of the file are stored relative to this position. */
    private long start;
    private long firstCluster = NOT_FOUND;
    private long cuesPosition = NOT_FOUND;
    private long infoPosition = NOT_FOUND;
    private long tracksPosition = NOT_FOUND;
    private long timestampScale = DEFAULT_TIMESTAMP_SCALE;
    private double durationTicks;
    private boolean infoFound;
    private TrackSelection tracks;

    /**
     * @throws VideoFormatException If the file isn't a WebM file or can't get played.
     */
    Segment(@NotNull EbmlReader reader, @NotNull ClusterFinder clusters) throws IOException {
        this.reader = reader;
        this.clusters = clusters;
        this.findSegment();
        this.readHead();
        if (this.tracks == null) throw new VideoFormatException(Problem.BROKEN_DATA, "no tracks");
        if (this.firstCluster == NOT_FOUND) throw new VideoFormatException(Problem.BROKEN_DATA, "no clusters");
    }

    private void findSegment() throws IOException {
        long end = this.reader.getEnd();
        if (!this.reader.readElement(0, end) || this.reader.getId() != ElementIds.EBML) throw new VideoFormatException(Problem.NOT_WEBM);
        if (this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE) throw new VideoFormatException(Problem.BROKEN_DATA, "invalid EBML header");
        long headerEnd = this.reader.getDataEnd();
        for (long child = this.reader.getDataPosition(); this.reader.readChild(child, headerEnd); child = this.reader.getDataEnd()) {
            if (this.reader.getId() == ElementIds.DOC_TYPE) {
                String type = this.reader.readString();
                if (!type.equals("webm") && !type.equals("matroska")) throw new VideoFormatException(Problem.NOT_WEBM);
            }
        }
        long position = headerEnd;
        while (this.reader.readElement(position, end)) {
            long size = this.reader.getDataSize();
            if (this.reader.getId() == ElementIds.SEGMENT) {
                this.start = this.reader.getDataPosition();
                if (size != EbmlReader.UNKNOWN_SIZE) this.limitReader(this.start + size);
                return;
            }
            if (size == EbmlReader.UNKNOWN_SIZE) break;
            position = this.reader.getDataEnd();
        }
        throw new VideoFormatException(Problem.BROKEN_DATA, "no segment");
    }

    /**
     * Several files can be stored behind each other in one file. Only the first one counts then. In all other cases the size of the segment doesn't matter, and because
     * it's wrong in files of recordings that got interrupted, it only gets used when there really is another file behind the segment.
     */
    private void limitReader(long segmentEnd) throws IOException {
        long end = this.reader.getEnd();
        if (segmentEnd >= end || this.reader.getAvailableEnd(this.start) < end || !this.reader.readElement(segmentEnd, end)) return;
        if (this.reader.getId() == ElementIds.EBML || this.reader.getId() == ElementIds.SEGMENT) this.reader.setLimit(segmentEnd);
    }

    /**
     * Goes through the elements of the segment up to the first cluster. If the tracks are missing there, the SeekHead or the elements behind the clusters have to help.
     */
    private void readHead() throws IOException {
        long position = this.start;
        while (true) {
            long end = this.reader.getEnd();
            boolean valid = this.reader.readElement(position, end);
            int id = this.reader.getId();
            long next = this.reader.getDataEnd();
            if (valid && id == ElementIds.CLUSTER) {
                if (this.firstCluster == NOT_FOUND) {
                    if (this.clusters.readTime(position) == NOT_FOUND) {
                        position = this.clusters.findFirst(position + 1, end);
                        if (position == NOT_FOUND) return;
                    }
                    this.firstCluster = position;
                    this.followSeekHead();
                }
                if (this.tracks != null) return;
                // Go into the cluster, because its size can be unknown. Its children get skipped one by one like all other elements.
                this.reader.readElement(position, end);
                position = this.reader.getDataPosition();
                continue;
            }
            if (!valid || this.reader.getDataSize() == EbmlReader.UNKNOWN_SIZE || next > end) {
                position = this.clusters.findFirst(position + 1, end);
                if (position == NOT_FOUND) return;
                continue;
            }
            switch (id) {
                case ElementIds.SEEK_HEAD -> this.readSeekHead(this.reader.getDataPosition(), next);
                case ElementIds.INFO -> this.readInfo();
                case ElementIds.TRACKS -> this.readTracks();
                case ElementIds.CUES -> this.cuesPosition = position;
                default -> {}
            }
            position = next;
        }
    }

    private void readSeekHead(long position, long end) throws IOException {
        long next;
        for (long child = position; this.reader.readChild(child, end); child = next) {
            next = this.reader.getDataEnd();
            if (this.reader.getId() != ElementIds.SEEK) continue;
            long id = 0;
            long target = NOT_FOUND;
            for (long value = this.reader.getDataPosition(); this.reader.readChild(value, next); value = this.reader.getDataEnd()) {
                if (this.reader.getId() == ElementIds.SEEK_ID) id = this.reader.readUnsigned(0);
                if (this.reader.getId() == ElementIds.SEEK_POSITION) target = this.toFilePosition(this.reader.readUnsigned(NOT_FOUND));
            }
            if (target == NOT_FOUND) continue;
            if (id == ElementIds.CUES) this.cuesPosition = target;
            if (id == ElementIds.INFO) this.infoPosition = target;
            if (id == ElementIds.TRACKS) this.tracksPosition = target;
        }
    }

    /**
     * Reads the Info and Tracks elements if they are behind the first cluster. There is no way around waiting for the tracks, but the Info element only gets read if it's
     * already there. The default values are right for nearly all files.
     */
    private void followSeekHead() throws IOException {
        long end = this.reader.getEnd();
        if (!this.infoFound && this.infoPosition != NOT_FOUND && this.reader.getAvailableEnd(this.infoPosition) >= end) {
            if (this.reader.readChild(this.infoPosition, end) && this.reader.getId() == ElementIds.INFO) this.readInfo();
        }
        if (this.tracks == null && this.tracksPosition != NOT_FOUND) {
            if (this.reader.readChild(this.tracksPosition, end) && this.reader.getId() == ElementIds.TRACKS) this.readTracks();
        }
    }

    private void readInfo() throws IOException {
        if (this.infoFound) return;
        this.infoFound = true;
        long end = this.reader.getDataEnd();
        for (long child = this.reader.getDataPosition(); this.reader.readChild(child, end); child = this.reader.getDataEnd()) {
            if (this.reader.getId() == ElementIds.TIMESTAMP_SCALE) this.timestampScale = this.reader.readUnsigned(DEFAULT_TIMESTAMP_SCALE, 1, MAX_TIMESTAMP_SCALE);
            if (this.reader.getId() == ElementIds.DURATION) this.durationTicks = this.reader.readFloat(0);
        }
    }

    private void readTracks() throws IOException {
        if (this.tracks == null) this.tracks = TrackSelection.read(this.reader);
    }

    /**
     * Converts a position that is stored in the file. Returns {@link #NOT_FOUND} if it's invalid.
     */
    long toFilePosition(long segmentPosition) {
        return (segmentPosition < 0 || segmentPosition > Long.MAX_VALUE - this.start) ? NOT_FOUND : this.start + segmentPosition;
    }

    long toNanos(long ticks) {
        if (Math.abs(ticks) > MAX_NANOS / this.timestampScale) return (ticks < 0) ? -MAX_NANOS : MAX_NANOS;
        return ticks * this.timestampScale;
    }

    long toTicks(long nanos) {
        return Math.floorDiv(nanos, this.timestampScale);
    }

    /**
     * Duration of the video like it's stored in the header, or -1 if it isn't there.
     */
    long getDurationNanos() {
        double nanos = this.durationTicks * this.timestampScale;
        // Also sorts out NaN
        return (nanos >= 1 && nanos <= MAX_NANOS) ? Math.round(nanos) : -1;
    }

    long getFirstCluster() {
        return this.firstCluster;
    }

    /**
     * Position of the Cues element, or -1 if the start of the file doesn't tell where it is.
     */
    long getCuesPosition() {
        return this.cuesPosition;
    }

    @NotNull
    TrackSelection getTracks() {
        return this.tracks;
    }

}
