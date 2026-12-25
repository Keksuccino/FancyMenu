package de.keksuccino.fancymenu.util.video.player;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Reads and decodes the audio of a video into a {@link PcmBuffer}, always up to a second ahead of playback. Only used by the worker thread of the player.<br><br>
 *
 * Every sample gets written to exactly the place in the buffer that belongs to its time: gaps get filled with silence and overlapping parts get cut off. So the buffer
 * never has holes, and the audio output only needs to play it without a pause to stay in sync, also over the end of a loop. Times are microseconds of the timeline of the
 * player, see {@link VideoTrack}.
 */
final class AudioTrack {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Audio before the start gets decoded too, because the first packets of a decoder don't sound right. */
    private static final long PRE_ROLL = 100_000L;
    /** The times in a file are rounded, so small differences to the length of the samples before are normal and don't mean that there is a gap. */
    private static final long MAX_TIME_ERROR = 60_000L;
    /**
     * Many files say that their audio starts a few milliseconds after the video, only because the first packet has no samples. The start can also be a bit too early, because
     * the times in most files are rounded to milliseconds. Both would make a small gap in every loop, so audio that starts between these times just starts at 0.
     */
    private static final long MIN_IGNORED_START = -1000L;
    private static final long MAX_IGNORED_START = 50_000L;
    /** Keeps one call of {@link #fill()} short. */
    private static final int MAX_PACKETS_PER_FILL = 8;

    private final Media media;
    private final PcmBuffer buffer;
    /** Guards the buffer. */
    private final Object lock;

    /** NULL while the track is released. */
    @Nullable
    private PacketReader reader;
    @Nullable
    private AudioDecoder decoder;
    private long offset;
    /** Packets before this time in the file don't get decoded. */
    private long decodeFrom;
    /** Time of the last packet in the file if it got left out because of {@link #decodeFrom}, otherwise -1. */
    private long skippedTime = -1L;
    private boolean finished;
    /** If the end of the loop got filled up with silence or cut off, so the next loop can follow. */
    private boolean ended;
    /** Number of the frame in the buffer that the next decoded sample belongs to. */
    private long position;
    private boolean positionKnown;
    /** End of the last sample in the time of the file, or -1 if it isn't known yet. */
    private long end = -1L;
    private boolean brokenPacketLogged;

    // What still has to get written into the buffer: first the silence, then the rest of the samples of the decoder
    private long silence;
    private int blockStart;
    private int blockEnd;

    AudioTrack(@NotNull Media media, @NotNull PcmBuffer buffer, @NotNull Object lock) {
        this.media = media;
        this.buffer = buffer;
        this.lock = lock;
    }

    /**
     * Starts at any position and empties the buffer.
     *
     * @param offset Where the loop starts on the timeline.
     */
    void start(long offset, long time) throws IOException {
        if (this.reader == null) this.reader = this.media.openAudioReader();
        if (this.decoder == null) this.decoder = this.media.createAudioDecoder();
        synchronized (this.lock) {
            this.buffer.reset(time);
        }
        this.moveTo(offset, time - offset);
    }

    /**
     * Goes on with the start of the next loop. Only allowed after {@link #endLoop(long)}, when {@link #isDrained()} is true.
     */
    void startNextLoop(long offset) throws IOException {
        this.moveTo(offset, 0L);
    }

    private void moveTo(long offset, long fileTime) throws IOException {
        this.offset = offset;
        this.skippedTime = -1L;
        this.finished = false;
        this.ended = false;
        this.silence = 0L;
        this.blockStart = 0;
        this.blockEnd = 0;
        this.positionKnown = false;
        this.decodeFrom = (fileTime <= 0L) ? Long.MIN_VALUE : (fileTime - PRE_ROLL);
        this.decoder.reset();
        this.reader.seek(Math.max(0L, fileTime - PRE_ROLL));
    }

    /**
     * Decodes until the buffer is full or some packets got decoded.
     *
     * @return If there was something to do.
     */
    boolean fill() throws IOException {
        boolean worked = false;
        for (int i = 0; i < MAX_PACKETS_PER_FILL; i++) {
            synchronized (this.lock) {
                int free = this.buffer.getFree();
                this.writePending();
                worked |= this.buffer.getFree() != free;
            }
            if (this.hasPending() || this.finished) return worked;
            MediaPacket packet = this.reader.read();
            worked = true;
            if ((packet == null) && (this.skippedTime >= 0L)) {
                // The start is behind the end of the audio. Its last packet has to get decoded to find out where exactly that is
                this.moveTo(this.offset, this.skippedTime);
            } else if (packet == null) {
                this.finished = true;
                if (this.end < 0L) this.end = 0L;
            } else if ((packet.timestamp() + packet.duration()) >= this.decodeFrom) {
                this.skippedTime = -1L;
                this.decode(packet);
            } else {
                this.skippedTime = packet.timestamp();
            }
        }
        return worked;
    }

    private void writePending() {
        if (this.silence > 0L) this.silence -= this.buffer.writeSilence(this.silence);
        if ((this.silence == 0L) && (this.blockStart < this.blockEnd)) this.blockStart += this.buffer.write(this.decoder.getSamples(), this.blockStart, this.blockEnd - this.blockStart);
    }

    private boolean hasPending() {
        return (this.silence > 0L) || (this.blockStart < this.blockEnd);
    }

    private void decode(@NotNull MediaPacket packet) {
        int frames;
        try {
            frames = this.decoder.decode(packet);
        } catch (IOException | RuntimeException ex) {
            // The next packet that works fills the gap with silence
            if (!this.brokenPacketLogged) LOGGER.warn("[FANCYMENU] A part of the audio of a video is broken and gets skipped.", ex);
            this.brokenPacketLogged = true;
            this.decoder.reset();
            return;
        }
        if (frames <= 0) return;
        synchronized (this.lock) {
            long expected = this.buffer.getFrame(this.offset + packet.timestamp());
            if (!this.positionKnown || (Math.abs(this.buffer.getTime(expected) - this.buffer.getTime(this.position)) > MAX_TIME_ERROR)) this.position = expected;
            boolean fileStart = !this.positionKnown && (this.decodeFrom == Long.MIN_VALUE);
            if (fileStart && (packet.timestamp() >= MIN_IGNORED_START) && (packet.timestamp() <= MAX_IGNORED_START)) this.position = this.buffer.getFrame(this.offset);
            this.positionKnown = true;
            int discarded = (int) Math.min(frames, Math.abs(this.buffer.getFrameCount(packet.discardPadding())));
            this.blockStart = (packet.discardPadding() < 0L) ? discarded : 0;
            this.blockEnd = (packet.discardPadding() > 0L) ? (frames - discarded) : frames;
            long firstFrame = this.position + this.blockStart;
            this.position += frames;
            this.end = this.buffer.getTime(firstFrame + (this.blockEnd - this.blockStart)) - this.offset;
            long gap = firstFrame - this.buffer.getWriteFrame();
            if (gap >= 0L) {
                this.silence = gap;
            } else {
                this.blockStart = (int) Math.min(this.blockEnd, this.blockStart - gap);
            }
        }
    }

    /**
     * Makes the audio end exactly at the given time, by adding silence or cutting off the end. Only allowed when the track is finished.
     */
    void endLoop(long time) {
        this.ended = true;
        synchronized (this.lock) {
            long missing = this.buffer.getFrame(time) - this.buffer.getWriteFrame();
            if (missing >= 0L) {
                this.silence = missing;
            } else {
                this.buffer.cutAt(time);
            }
        }
    }

    /**
     * Frees the decoder. The track can start again later.
     */
    void release() {
        this.decoder = null;
        this.finished = false;
        this.ended = false;
    }

    void close() {
        this.release();
        PacketReader reader = this.reader;
        this.reader = null;
        if (reader != null) reader.close();
    }

    boolean isReleased() {
        return this.decoder == null;
    }

    /**
     * If everything up to the end of the audio is in the buffer.
     */
    boolean isFinished() {
        return this.finished && !this.hasPending();
    }

    /**
     * If everything up to the end of the loop is in the buffer.
     */
    boolean isDrained() {
        return this.ended && !this.hasPending();
    }

    boolean isEnded() {
        return this.ended;
    }

    long getOffset() {
        return this.offset;
    }

    /**
     * End of the audio in the time of the file, or -1 if it isn't known yet.
     */
    long getEnd() {
        return this.finished ? this.end : -1L;
    }

}
