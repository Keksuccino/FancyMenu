package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.player.PlaybackEngine.Seek;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * Everything a {@link PlaybackEngine} does on its worker thread: opening the video, reading it, feeding the decoders and preparing the next loop. All methods belong to the
 * worker thread.
 */
final class PlaybackWorker {

    /** The return value of {@link #work()} when the engine is closed. */
    static final long FINISHED = -1L;
    /** The return value of {@link #work()} when there is nothing to do until something changes. */
    static final long WAIT_FOR_CHANGE = Long.MAX_VALUE;
    private static final long PLAYING_WAIT_NANOS = 50_000_000L;
    private static final long PICTURE_WAIT_MILLIS = 5L;
    private static final long AUDIO_BUFFER_LENGTH = 1_000_000L;
    /** Picture and sound rarely end at exactly the same time. If the difference is smaller than this, the longer one gets cut off, because a pause would be more annoying. */
    private static final long MAX_CUT_OFF = 100_000L;
    /** If the sound is only this many pictures longer, the last picture stays a bit longer instead, so nothing of the sound is missing. */
    private static final double MAX_LONGER_PICTURES = 1.5D;
    private static final long MIN_LENGTH = 10_000L;

    private final PlaybackEngine engine;
    private final Object lock;
    @Nullable
    private volatile Media media;
    private VideoTrack video;
    /** NULL if the video has no audio. */
    @Nullable
    private AudioTrack audio;
    /** The last seek that got started. */
    @Nullable
    private Seek activeSeek;

    PlaybackWorker(@NotNull PlaybackEngine engine) {
        this.engine = engine;
        this.lock = engine.lock;
    }

    /**
     * Works until the engine gets closed.
     */
    void run() {
        try {
            long wait;
            while ((wait = this.work()) != FINISHED) {
                if (wait > 0L) this.engine.awaitWorkRequest(wait);
            }
        } catch (InterruptedException ex) {
            this.engine.close();
            this.releaseEverything();
        }
    }

    /**
     * Does the next small piece of work.
     *
     * @return How many nanoseconds the thread can wait if nothing changes until then, or {@link #FINISHED}.
     */
    long work() throws InterruptedException {
        this.engine.clearWorkRequest();
        try {
            if (this.isDead()) {
                this.releaseEverything();
                return this.engine.closed ? FINISHED : WAIT_FOR_CHANGE;
            }
            return this.play();
        } catch (PacketReader.CancelledException ex) {
            // The next call takes care of what is more important
            this.activeSeek = null;
        } catch (IOException | RuntimeException ex) {
            this.engine.fail(ex);
        } catch (OutOfMemoryError | StackOverflowError | LinkageError ex) {
            this.engine.fail(new IOException("Unexpected error while playing a video", ex));
        }
        return 0L;
    }

    private boolean isDead() {
        synchronized (this.lock) {
            return this.engine.isDead();
        }
    }

    private long play() throws IOException, InterruptedException {
        if (this.media == null) this.open();
        this.startPendingSeek();
        this.updateVideoTrack();
        this.updateAudioTrack();
        boolean worked = false;
        if (!this.video.isReleased()) {
            worked = this.video.pump();
            this.checkPictures();
            worked |= this.stageNextPicture();
        }
        if ((this.audio != null) && !this.audio.isReleased()) worked |= this.audio.fill();
        worked |= this.prepareNextLoop();
        this.checkAudio();
        if (worked || (!this.video.isReleased() && this.video.awaitPicture(PICTURE_WAIT_MILLIS))) return 0L;
        return this.getWaitTime();
    }

    private void open() throws IOException {
        // A seek can't cancel opening the video, because it needs the opened video itself
        Media media = this.engine.source.open(() -> this.engine.closed || ((this.media != null) && (this.engine.pendingSeek != null)));
        MediaInfo info = media.getInfo();
        PcmBuffer audioBuffer = info.hasAudio() ? new PcmBuffer(info.sampleRate(), info.channels(), (int) ((info.sampleRate() * AUDIO_BUFFER_LENGTH) / 1_000_000L)) : null;
        this.video = new VideoTrack(media, this.engine.pictures, this.engine.clock, this.lock, this.engine.nanoTime);
        this.audio = (audioBuffer != null) ? new AudioTrack(media, audioBuffer, this.lock) : null;
        this.media = media;
        synchronized (this.lock) {
            this.engine.info = info;
            this.engine.audioBuffer = audioBuffer;
            if (this.engine.pendingSeek == null) this.engine.pendingSeek = new Seek(0L, true);
        }
    }

    private void startPendingSeek() throws IOException {
        Seek seek;
        synchronized (this.lock) {
            seek = this.engine.pendingSeek;
            if (seek == null) return;
            if (!seek.exact() && this.isFastSeekUnfinished()) return;
            this.engine.pendingSeek = null;
            this.engine.picturesOutdated = false;
            this.engine.requirePicture();
            this.engine.pictureMissing = true;
            this.engine.clock.setLimit(Long.MAX_VALUE, this.engine.nanoTime.getAsLong());
            this.engine.markAudioOutdated();
            this.clearPictures();
        }
        this.activeSeek = seek;
        long duration = this.engine.getDuration();
        long time = (duration > 0L) ? Math.min(seek.time(), duration) : seek.time();
        this.setVideoReleased(false);
        if (seek.exact()) {
            this.video.start(0L, time);
        } else {
            time = Math.max(0L, this.video.startAtKeyFrame(0L, time));
        }
        synchronized (this.lock) {
            if (this.engine.pendingSeek == null) this.engine.clock.set(time, this.engine.nanoTime.getAsLong());
        }
    }

    /**
     * While somebody drags a seek bar, every key frame gets shown before the next seek starts. Otherwise, there would be nothing to see until the mouse stops.
     */
    private boolean isFastSeekUnfinished() {
        if ((this.activeSeek == null) || this.activeSeek.exact() || this.engine.picturesOutdated) return false;
        // Waiting for a picture that never gets shown would take forever, like after a seek to a broken key frame
        return this.engine.pictureNeeded || (this.engine.pictureMissing && this.engine.hasPictureToShow() && this.engine.isVisible(this.engine.nanoTime.getAsLong()));
    }

    /**
     * Starts and stops the video decoder, depending on if somebody needs its pictures.
     */
    private void updateVideoTrack() throws IOException {
        long time;
        long loopStart;
        boolean needed;
        boolean tooFarBehind;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            boolean visible = this.engine.isVisible(now);
            boolean playing = this.engine.playing;
            time = this.engine.clock.get(now);
            loopStart = this.engine.loopStart;
            needed = this.engine.pictureNeeded || (this.engine.pendingSteps > 0) || (visible && (playing || this.engine.pictureMissing));
            if (!needed && !this.video.isReleased() && (playing || this.engine.isIdle(now))) {
                if (playing || (this.engine.pictures.findDue(time, 0L) != null)) this.engine.pictureMissing = true;
                this.engine.videoReleased = true;
                // Nobody sees if the first pictures come too late
                this.engine.preparingPictures = false;
                this.clearPictures();
            }
            needed |= !this.engine.videoReleased;
            tooFarBehind = this.engine.clock.isRunning() && (this.video.getOffset() < loopStart) && ((time - this.video.getPosition()) > VideoTrack.JUMP_LATENESS);
        }
        if (!needed) {
            this.video.release();
        } else if (this.video.isReleased() || tooFarBehind) {
            this.setVideoReleased(false);
            this.video.start(loopStart, time);
        }
    }

    private void setVideoReleased(boolean released) {
        synchronized (this.lock) {
            this.engine.videoReleased = released;
        }
    }

    private void clearPictures() {
        this.engine.pictures.clear();
        this.engine.stagedPicture = null;
    }

    private void updateAudioTrack() throws IOException {
        if (this.audio == null) return;
        long time;
        long loopStart;
        int generation;
        boolean start;
        boolean release;
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            time = this.engine.clock.get(now);
            loopStart = this.engine.loopStart;
            generation = this.engine.getAudioGeneration();
            boolean idle = this.engine.isIdle(now);
            // The start gets prepared early, so the video plays right away when somebody starts it
            boolean needed = this.engine.playing || (this.engine.atStart && !idle);
            start = needed && this.engine.audioOutdated && (this.engine.pendingSeek == null) && !this.isFastSeekUnfinished();
            release = idle && !this.audio.isReleased();
            if (release) this.engine.markAudioOutdated();
        }
        if (release) {
            this.audio.release();
            this.engine.wakeAudio();
        }
        if (!start) return;
        this.audio.start(loopStart, time);
        synchronized (this.lock) {
            if (generation == this.engine.getAudioGeneration()) this.engine.audioOutdated = false;
        }
    }

    private void checkPictures() throws IOException {
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            this.engine.pictureInterval = this.video.getInterval();
            if (this.engine.pictureNeeded && (!this.engine.pictures.isEmpty() || this.video.isDrained())) {
                if (!this.video.hadPicture()) {
                    VideoFormatException problem = this.video.getLastProblem();
                    throw (problem != null) ? problem : new VideoFormatException(Problem.BROKEN_DATA, "no pictures");
                }
                this.engine.onPictureReady(now);
                this.engine.loaded = true;
                DecodedPicture picture = this.engine.pictures.getFirst();
                MediaInfo info = this.engine.info;
                if ((picture != null) && ((info.width() <= 0) || (info.height() <= 0))) this.engine.info = info.withSize(picture.width, picture.height);
            }
            if (!this.engine.pictureNeeded && this.video.hasEnoughPictures()) this.engine.preparingPictures = false;
            this.engine.applySteps();
            // There is no next picture
            if (this.video.isDrained() && (!this.engine.loop || (this.engine.length < 0L))) this.engine.pendingSteps = 0;
            // Keeps the video in sync for a while when the game doesn't render. The render thread itself decides about the pictures that are just a bit late
            if (this.engine.clock.isRunning()) this.engine.pictures.dropLate(this.engine.clock.get(now) - this.engine.pictureInterval);
            this.engine.advance(now);
        }
    }

    /**
     * Copies the pixels of the next picture before the render thread needs them.
     */
    private boolean stageNextPicture() {
        synchronized (this.engine.pictureLock) {
            DecodedPicture picture;
            synchronized (this.lock) {
                picture = this.engine.findPictureToStage(this.engine.nanoTime.getAsLong());
            }
            if (picture == null) return false;
            this.engine.sink.stage(picture);
            synchronized (this.lock) {
                this.engine.stagedPicture = picture;
            }
        }
        return true;
    }

    /**
     * Both tracks go on with the next loop as soon as they are at the end of the video, long before the clock gets there.
     */
    private boolean prepareNextLoop() throws IOException {
        long length;
        boolean loop;
        synchronized (this.lock) {
            length = this.engine.length;
            loop = this.engine.loop;
        }
        if (length < 0L) {
            length = this.findLength();
            if (length < 0L) return false;
            synchronized (this.lock) {
                this.engine.setLength(length);
            }
        }
        boolean worked = false;
        if ((this.audio != null) && this.audio.isFinished() && !this.audio.isEnded()) {
            this.audio.endLoop(this.audio.getOffset() + length);
            worked = true;
        }
        if (!loop) return worked;
        if ((this.audio != null) && this.audio.isDrained()) {
            this.audio.startNextLoop(this.audio.getOffset() + length);
            worked = true;
        }
        if (!this.video.isReleased() && this.video.isFinished()) {
            this.video.startNextLoop(this.video.getOffset() + length);
            worked = true;
        }
        return worked;
    }

    /**
     * Finds out how long the video is as soon as that's possible without waiting.
     */
    private long findLength() throws IOException {
        long videoEnd = this.video.getEnd();
        if (this.audio == null) {
            // Nobody decodes the video at the moment, so it never gets to its end on its own
            if ((videoEnd < 0L) && this.video.isReleased()) videoEnd = this.video.findApproximateEnd();
            return (videoEnd >= 0L) ? Math.max(MIN_LENGTH, videoEnd) : -1L;
        }
        long audioEnd = this.audio.getEnd();
        if (audioEnd < 0L) return -1L;
        // The audio is read much further than the video, so the end of the video has to get searched to have enough time for preparing the next loop
        if (videoEnd < 0L) videoEnd = this.video.findEnd();
        boolean similar = (audioEnd > 0L) && (Math.abs(videoEnd - audioEnd) <= MAX_CUT_OFF);
        boolean cutAudio = similar && (audioEnd > (videoEnd + (MAX_LONGER_PICTURES * this.video.getInterval())));
        long length = similar ? (cutAudio ? videoEnd : audioEnd) : Math.max(videoEnd, audioEnd);
        return Math.max(MIN_LENGTH, length);
    }

    private void checkAudio() {
        if (this.audio == null) return;
        boolean wake;
        synchronized (this.lock) {
            this.engine.audioDrained = !this.engine.audioOutdated && this.audio.isDrained();
            wake = this.engine.mayPlay() && !this.engine.clock.isRunning();
        }
        if (wake) this.engine.wakeAudio();
    }

    private long getWaitTime() {
        synchronized (this.lock) {
            long now = this.engine.nanoTime.getAsLong();
            // Nobody else notices the end of a video without audio that isn't visible
            this.engine.advance(now);
            if (this.engine.playing || (this.engine.pendingSeek != null)) return PLAYING_WAIT_NANOS;
            boolean released = this.video.isReleased() && ((this.audio == null) || this.audio.isReleased());
            return released ? WAIT_FOR_CHANGE : Math.max(1_000_000L, (this.engine.lastUseNanos + PlaybackEngine.IDLE_NANOS) - now);
        }
    }

    private void releaseEverything() {
        synchronized (this.engine.pictureLock) {
            synchronized (this.lock) {
                this.clearPictures();
            }
            // After an error, the last picture stays on screen until the engine gets closed
            if (this.engine.closed) this.engine.sink.close();
        }
        if (this.video != null) this.video.close();
        if (this.audio != null) this.audio.close();
        if (this.media != null) this.media.close();
        this.engine.source.close();
    }

}
