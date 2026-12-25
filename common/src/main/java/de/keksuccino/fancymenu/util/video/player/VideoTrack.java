package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import de.keksuccino.fancymenu.util.video.av1.Av1Decoder.Degradation;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.function.LongSupplier;

/**
 * Reads and decodes the pictures of a video and puts them into the {@link PictureQueue}, always a few ahead of playback. Only used by the worker thread of the player.<br><br>
 *
 * Times are microseconds of the timeline of the player, which goes on without a jump when the video loops: every loop has an offset that gets added to the times in the file.
 * The pictures carry the time on the timeline as their timestamp.
 */
final class VideoTrack {

    private static final Logger LOGGER = LogManager.getLogger();

    /** Pictures that are this late lead to leaving out frames right away, without waiting for the {@link DegradationController}. */
    private static final long SKIP_LATENESS = 250_000L;
    /** A video that is this late jumps to the next key frame. */
    static final long JUMP_LATENESS = 500_000L;
    /** Decoding a key frame takes time, so the one to jump to can be a bit in the future. */
    private static final long JUMP_LEAD = 200_000L;
    private static final long JUMP_CHECK_INTERVAL = 250_000L;
    /** The finished pictures and the ones in the works shouldn't need much more memory than this. */
    private static final long PICTURE_MEMORY = 40L * 1024L * 1024L;
    private static final int MIN_PICTURES = 6;
    private static final int MAX_PICTURES = 12;
    private static final long DEFAULT_INTERVAL = 33_333L;
    private static final int MAX_BROKEN_PARTS = 20;
    /** Later than every video, but still far away from an overflow. */
    private static final long END_OF_VIDEO = 1L << 50;

    private final Media media;
    private final PictureQueue queue;
    private final MediaClock clock;
    /** Guards the queue and the clock. */
    private final Object lock;
    private final LongSupplier nanoTime;
    private final DegradationController degradation = new DegradationController();
    private final int maxPictures;

    @Nullable
    private PacketReader reader;
    /** NULL while the track is released. */
    @Nullable
    private PictureDecoder decoder;
    /** The packet after the one that got submitted last. It gets read early, because it tells how long the picture before it is visible. */
    @Nullable
    private MediaPacket nextPacket;
    private boolean finished;
    private long offset;
    /** The first picture that gets shown is the one that is visible at this time. */
    private long target;
    /** Pictures before this time only get decoded because later ones need them. Unknown (the maximum) until the packet of the target got read. */
    private long showFrom;
    /** True from a start until the pictures aren't late anymore, so the time it takes doesn't count as slow decoding. */
    private boolean catchingUp;
    private long nextJumpCheck;
    /** The highest time of all packets since the last start or jump, in the time of the file. */
    private long furthestTime;
    private long interval;
    /** End of the last picture in the time of the file, or -1 if it isn't known yet. */
    private long end = -1L;
    /** How many parts of the video had problems since the last picture. A part ends at the next key frame. */
    private int brokenParts;
    private boolean inBrokenPart;
    private boolean hadPicture;
    @Nullable
    private VideoFormatException lastProblem;

    VideoTrack(@NotNull Media media, @NotNull PictureQueue queue, @NotNull MediaClock clock, @NotNull Object lock, @NotNull LongSupplier nanoTime) {
        this.media = media;
        this.queue = queue;
        this.clock = clock;
        this.lock = lock;
        this.nanoTime = nanoTime;
        MediaInfo info = media.getInfo();
        long pictureBytes = ((long) info.width() * info.height() * 3L) / 2L;
        this.maxPictures = (pictureBytes > 0L) ? (int) Math.max(MIN_PICTURES, Math.min(MAX_PICTURES, PICTURE_MEMORY / pictureBytes)) : MIN_PICTURES;
        this.interval = (info.framesPerSecond() > 0.0D) ? Math.round(1_000_000.0D / info.framesPerSecond()) : DEFAULT_INTERVAL;
    }

    /**
     * Starts at any position. Throws away what the decoder works on, but not the pictures that are in the queue already.
     *
     * @param offset Where the loop starts on the timeline.
     * @param target The first picture is the one that is visible at this time.
     */
    void start(long offset, long target) throws IOException {
        this.prepareDecoder();
        this.moveTo(offset, target - offset);
        this.target = target;
        this.catchingUp = true;
    }

    /**
     * Like {@link #start(long, long)}, but starts with the key frame at or before the target, which is much faster.
     *
     * @return Time of the key frame.
     */
    long startAtKeyFrame(long offset, long target) throws IOException {
        this.start(offset, target);
        this.nextPacket = this.reader.read();
        this.target = (this.nextPacket != null) ? (offset + this.nextPacket.timestamp()) : target;
        return this.target;
    }

    /**
     * Goes on with the first picture of the next loop, without throwing any pictures away.
     */
    void startNextLoop(long offset) throws IOException {
        this.moveTo(offset, 0L);
        this.target = offset;
        // The decoder can still have pictures of the last loop, which have to get shown too
        this.showFrom = Long.MIN_VALUE;
    }

    private void prepareDecoder() throws IOException {
        if (this.reader == null) this.reader = this.media.openVideoReader();
        if (this.decoder == null) {
            this.decoder = this.media.createPictureDecoder();
        } else {
            this.decoder.reset();
        }
    }

    private void moveTo(long offset, long fileTime) throws IOException {
        this.nextPacket = null;
        this.finished = false;
        this.offset = offset;
        this.showFrom = Long.MAX_VALUE;
        this.nextJumpCheck = Long.MIN_VALUE;
        this.furthestTime = Long.MIN_VALUE;
        this.reader.seek(Math.max(0L, fileTime));
    }

    /**
     * Collects finished pictures and submits the next packet if there is space.
     *
     * @return If there was something to do.
     */
    boolean pump() throws IOException {
        boolean worked = false;
        DecodedPicture picture;
        while ((picture = this.decoder.poll()) != null) {
            this.accept(picture);
            worked = true;
        }
        if (this.finished) return worked;
        int waiting;
        boolean playing;
        long time;
        synchronized (this.lock) {
            waiting = this.queue.size();
            playing = this.clock.isRunning();
            time = this.clock.get(this.nanoTime.getAsLong());
        }
        if ((waiting + this.decoder.getPendingPictures()) >= this.maxPictures) return worked;
        if (playing) this.jumpIfFarBehind(time);
        this.submitNextPacket(playing ? time : Long.MIN_VALUE);
        return true;
    }

    /**
     * Waits a moment for the next picture if the decoder works on some.
     *
     * @return If there are pictures in the works.
     */
    boolean awaitPicture(long timeoutMillis) throws InterruptedException, VideoFormatException {
        if (this.decoder.getPendingPictures() == 0) return false;
        DecodedPicture picture = this.decoder.await(timeoutMillis);
        if (picture != null) this.accept(picture);
        return true;
    }

    private void accept(@NotNull DecodedPicture picture) throws VideoFormatException {
        // Normally that gets noticed when opening the video, but not every file tells it there
        if (picture.sequence.isHdr()) {
            picture.release();
            throw new VideoFormatException(Problem.HDR);
        }
        this.hadPicture = true;
        this.brokenParts = 0;
        if (picture.timestamp < this.showFrom) {
            picture.release();
            return;
        }
        long now = this.nanoTime.getAsLong();
        synchronized (this.lock) {
            this.queue.add(picture);
            if (!this.clock.isRunning()) return;
            long lateness = Math.max(0L, this.clock.get(now) - picture.timestamp);
            if (lateness == 0L) this.catchingUp = false;
            if (!this.catchingUp) this.degradation.update(lateness, this.queue.size() >= (this.maxPictures / 2), now);
        }
    }

    /**
     * When decoding is much too slow or the video starts again while the audio plays, going on at a later key frame is the fastest way to get back in sync.
     */
    private void jumpIfFarBehind(long time) throws IOException {
        MediaPacket packet = this.nextPacket;
        if ((packet == null) || (time < this.nextJumpCheck) || ((time - (this.offset + packet.timestamp())) < JUMP_LATENESS)) return;
        this.nextJumpCheck = time + JUMP_CHECK_INTERVAL;
        long fileTime = (time + JUMP_LEAD) - this.offset;
        long keyFrame = this.reader.findKeyFrame(fileTime);
        // Broken files can have times that go back, and jumping to the same key frame again would never end
        if (keyFrame <= Math.max(packet.timestamp(), this.furthestTime)) return;
        this.decoder.reset();
        this.moveTo(this.offset, fileTime);
        this.nextJumpCheck = time + JUMP_CHECK_INTERVAL;
        this.target = this.offset + keyFrame;
        this.catchingUp = true;
    }

    /**
     * @param time Current time, or the minimum if the video doesn't play.
     */
    private void submitNextPacket(long time) throws IOException {
        if (this.nextPacket == null) this.nextPacket = this.reader.read();
        MediaPacket packet = this.nextPacket;
        if (packet == null) {
            this.finish(this.end);
            return;
        }
        this.furthestTime = Math.max(this.furthestTime, packet.timestamp());
        this.nextPacket = this.reader.read();
        long packetEnd = this.getEnd(packet, this.nextPacket);
        if (this.nextPacket == null) this.finish(packetEnd);
        if (packet.keyFrame()) this.inBrokenPart = false;

        long timestamp = this.offset + packet.timestamp();
        // The last picture stays visible forever
        long visibleUntil = (this.nextPacket == null) ? Long.MAX_VALUE : (this.offset + packetEnd);
        if ((visibleUntil > this.target) && (this.showFrom == Long.MAX_VALUE)) this.showFrom = timestamp;
        boolean neverShown = visibleUntil <= this.target;
        boolean tooLate = visibleUntil <= (time - (this.catchingUp ? 0L : SKIP_LATENESS));
        this.decoder.setDegradation((neverShown || tooLate) ? Degradation.SKIP_FRAMES : this.degradation.getLevel());
        try {
            this.decoder.submit(packet, timestamp);
        } catch (VideoFormatException ex) {
            this.handleProblem(ex);
        }
    }

    /**
     * The decoder leaves out everything that needs the broken data on its own, so this only decides if it's worth to go on.
     */
    private void handleProblem(@NotNull VideoFormatException ex) throws VideoFormatException {
        if (ex.getProblem() != Problem.BROKEN_DATA) throw ex;
        if (!this.inBrokenPart && (++this.brokenParts > MAX_BROKEN_PARTS)) throw ex;
        this.inBrokenPart = true;
        if (this.lastProblem == null) LOGGER.warn("[FANCYMENU] A part of a video is broken and gets skipped.", ex);
        this.lastProblem = ex;
    }

    private long getEnd(@NotNull MediaPacket packet, @Nullable MediaPacket next) {
        if (next != null) {
            long difference = next.timestamp() - packet.timestamp();
            if (difference > 0L) this.interval = difference;
            return Math.max(packet.timestamp(), next.timestamp());
        }
        return packet.timestamp() + ((packet.duration() > 0L) ? packet.duration() : this.interval);
    }

    private void finish(long end) {
        this.finished = true;
        this.end = Math.max(0L, end);
    }

    /**
     * Frees the decoder and all pictures it has. The track can start again later.
     */
    void release() {
        PictureDecoder decoder = this.decoder;
        this.decoder = null;
        this.nextPacket = null;
        if (decoder != null) decoder.close();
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
     * If the decoder got everything up to the end of the video.
     */
    boolean isFinished() {
        return this.finished;
    }

    /**
     * If all pictures up to the end of the video are finished.
     */
    boolean isDrained() {
        return this.finished && (this.decoder.getPendingPictures() == 0);
    }

    /**
     * If the queue is as full as it gets, which is also the case when there are no more pictures. Needs the lock.
     */
    boolean hasEnoughPictures() {
        return (this.queue.size() >= this.maxPictures) || this.isDrained();
    }

    long getOffset() {
        return this.offset;
    }

    /**
     * How far the video got decoded, or the maximum if that isn't clear right now.
     */
    long getPosition() {
        if (this.nextPacket != null) return this.offset + this.nextPacket.timestamp();
        return this.finished ? (this.offset + this.end) : Long.MAX_VALUE;
    }

    /**
     * Searches the end of the last picture, in the time of the file. Doesn't change the position.
     */
    long findEnd() throws IOException {
        if (this.end >= 0L) return this.end;
        long lastTimestamp = 0L;
        long lastDuration = this.interval;
        try (PacketReader reader = this.media.openVideoReader()) {
            reader.seek(END_OF_VIDEO);
            MediaPacket packet;
            while ((packet = reader.read()) != null) {
                if (packet.duration() > 0L) {
                    lastDuration = packet.duration();
                } else if ((lastTimestamp > 0L) && (packet.timestamp() > lastTimestamp)) {
                    lastDuration = packet.timestamp() - lastTimestamp;
                }
                lastTimestamp = Math.max(lastTimestamp, packet.timestamp());
            }
        }
        this.end = lastTimestamp + lastDuration;
        return this.end;
    }

    /**
     * Like {@link #findEnd()}, but only gives what the file tells about its duration. Never waits for a download.
     *
     * @return -1 if it isn't known yet.
     */
    long findApproximateEnd() throws IOException {
        if (this.reader == null) return -1L;
        return this.reader.findEnd();
    }

    /**
     * End of the video in the time of the file, or -1 if it isn't known yet.
     */
    long getEnd() {
        return this.end;
    }

    /**
     * Time between the last two pictures.
     */
    long getInterval() {
        return this.interval;
    }

    boolean hadPicture() {
        return this.hadPicture;
    }

    /**
     * What was wrong with the last broken data, or NULL if there was none.
     */
    @Nullable
    VideoFormatException getLastProblem() {
        return this.lastProblem;
    }

}
