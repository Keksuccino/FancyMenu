package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.webm.WebmDemuxer;
import de.keksuccino.fancymenu.util.video.webm.WebmPacket;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

final class WebmPacketReader implements PacketReader {

    private static final long NANOS_PER_MICRO = 1000L;

    private final WebmDemuxer demuxer;

    WebmPacketReader(@NotNull WebmDemuxer demuxer, @NotNull WebmPacket.TrackType track) {
        this.demuxer = demuxer;
        demuxer.setTrack(track);
    }

    @Override
    @Nullable
    public MediaPacket read() throws IOException {
        WebmPacket packet = this.demuxer.readPacket();
        if (packet == null) return null;
        return new MediaPacket(packet.data(), packet.offset(), packet.size(), toMicros(packet.timestampNanos()), packet.durationNanos() / NANOS_PER_MICRO, packet.discardPaddingNanos() / NANOS_PER_MICRO, packet.keyFrame());
    }

    @Override
    public void seek(long time) throws IOException {
        this.demuxer.seek(toNanos(time));
    }

    @Override
    public long findKeyFrame(long time) throws IOException {
        return toMicros(this.demuxer.findKeyFrame(toNanos(time)));
    }

    @Override
    public long findEnd() throws IOException {
        long duration = this.demuxer.findDurationNanos();
        return (duration < 0L) ? -1L : (duration / NANOS_PER_MICRO);
    }

    private static long toMicros(long nanos) {
        return Math.floorDiv(nanos + (NANOS_PER_MICRO / 2L), NANOS_PER_MICRO);
    }

    /**
     * Gives the end of the microsecond. Otherwise, going to the rounded time of a key frame could end up at the key frame before it.
     */
    private static long toNanos(long micros) {
        return (micros * NANOS_PER_MICRO) + (NANOS_PER_MICRO - 1L);
    }

    @Override
    public void close() {
        try {
            this.demuxer.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

}
