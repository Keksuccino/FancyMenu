package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Plays one video. This is the heart of the {@link VideoPlayer}, without anything that needs Minecraft, a GPU or a sound card. All times are microseconds.<br><br>
 *
 * <b>Threads:</b> The worker thread ({@link PlaybackWorker}) reads the file and feeds the decoders. The audio thread ({@link AudioFeeder}) moves the decoded audio to the
 * sound card and keeps the clock in sync with it. The render thread only picks the picture that fits to the clock ({@link #renderFrame()}). Everything else can get called by
 * any thread and only writes down what should happen. All fields that aren't final are guarded by {@link #lock}, which never gets held while something slow happens.
 * {@link #pictureLock} makes sure that no picture gets released while another thread copies it, and it always gets locked before {@link #lock}.<br><br>
 *
 * <b>Timeline:</b> The clock and the timestamps of the decoded pictures and audio don't jump back when the video loops, every loop just starts later on the timeline
 * ({@link #loopStart}). So the start of the next loop gets prepared like any other part of the video, and there is no gap.<br><br>
 *
 * <b>Start:</b> The clock only starts when there are some finished pictures in advance ({@link #preparingPictures}). The decoder needs a moment to get up to speed, especially for
 * the first video, because Java still has to compile it. Without waiting, the first pictures after the start would come too late.<br><br>
 *
 * <b>Nobody watches:</b> When no frame got rendered for {@link #INVISIBLE_NANOS}, only the audio goes on. When a video doesn't play for {@link #IDLE_NANOS}, all decoders get
 * freed. They start again on their own at the right position as soon as they are needed.
 */
final class PlaybackEngine {

    static final long INVISIBLE_NANOS = 2_000_000_000L;
    static final long IDLE_NANOS = 30_000_000_000L;
    /** Audio only starts when at least this much of it is there. */
    private static final long MIN_START_AUDIO = 100_000L;
    /** How long the first start of a video waits for more pictures after the first one is there. */
    static final long MAX_FIRST_PREPARATION_NANOS = 1_000_000_000L;
    /** The same for every other start, like after a seek. The decoder is fast by then, and nobody wants to wait after a click. */
    static final long MAX_PREPARATION_NANOS = 250_000_000L;

    final MediaSource source;
    final PictureSink sink;
    final LongSupplier nanoTime;
    private final Listener listener;
    private final Executor listenerExecutor;
    private final Consumer<AudioFeeder> audioWaker;
    private final AudioFeeder audioFeeder;
    private final PlaybackWorker worker;

    final Object lock = new Object();
    final Object pictureLock = new Object();
    final MediaClock clock = new MediaClock();
    final PictureQueue pictures = new PictureQueue();
    private final FrameTimeFilter frameTimes = new FrameTimeFilter();
    private final ArrayDeque<Runnable> events = new ArrayDeque<>();

    // What should happen. The volatile fields get written with the lock, but also read without it
    boolean playing;
    boolean loop;
    private double speed = 1.0D;
    @Nullable
    volatile Seek pendingSeek;
    /** If the last requested seek wasn't an exact one. */
    private boolean fastSeeking;
    int pendingSteps;
    volatile boolean closed;
    private boolean workRequested;

    // Where playback is
    private VideoPlayerState state = VideoPlayerState.LOADING;
    @Nullable
    private volatile Exception error;
    @Nullable
    volatile MediaInfo info;
    /** If the first picture is or was there. */
    boolean loaded;
    /** If the video waits at its start, because it didn't get started yet or got stopped. */
    boolean atStart = true;
    private boolean ended;
    private int completedCycles;
    /** Where the loop that is playing right now starts on the timeline. */
    long loopStart;
    /** How long one loop is, or -1 if it isn't known yet. */
    long length = -1L;
    /** When the video stopped playing or got controlled the last time. */
    long lastUseNanos;

    // Pictures
    /** If playback has to wait for a picture, like after a seek. */
    boolean pictureNeeded = true;
    /** If playback has to wait until the picture queue is full, but never longer than {@link #getPreparationNanos(long)}. Always starts together with {@link #pictureNeeded}. */
    boolean preparingPictures = true;
    /** When the first picture of the current position was there. */
    private long firstPictureNanos;
    /** If the clock ever ran. */
    private boolean startedBefore;
    /** If the current position has a picture that isn't on screen yet. */
    boolean pictureMissing = true;
    /** If the pictures in the queue belong to the position before a seek. */
    boolean picturesOutdated;
    /** If the video decoder has to get started before there are more pictures. */
    boolean videoReleased = true;
    /** The picture whose pixels are already in the sink. */
    @Nullable
    DecodedPicture stagedPicture;
    /** If the picture in the sink should be on screen already, but couldn't get uploaded yet. It must not get replaced by the next one before that. */
    private boolean uploadPending;
    /** Position of the picture in the sink. */
    private long uploadPosition;
    /** Position of the picture that is on screen, or -1 if there is none yet. */
    private long shownPosition = -1L;
    long pictureInterval = 1_000_000L / 60L;
    long lastFrameNanos;
    /** Like {@link #lastFrameNanos}, but smoothed by the {@link FrameTimeFilter}. */
    private long lastFrameTime;

    // Audio
    /** NULL if the video has no audio. */
    @Nullable
    PcmBuffer audioBuffer;
    /** If the audio buffer doesn't belong to the current position. */
    boolean audioOutdated = true;
    /** Changes when the content of the audio buffer gets outdated, because then everything that is already in the audio output is outdated too. */
    private int audioGeneration;
    /** If the audio output got the first samples since the last time the audio ran out. From then on, it doesn't matter anymore how much is left in the audio buffer. */
    boolean audioStarted;
    /** If everything up to the end of the video is in the audio buffer, so it's normal that it gets empty. */
    boolean audioDrained;

    /**
     * @param listenerExecutor Runs everything that calls the listener. Must not run it right away, but has to keep the order.
     * @param audioWaker Has to make the audio thread call {@link AudioFeeder#service()} soon.
     */
    PlaybackEngine(@NotNull MediaSource source, @NotNull PictureSink sink, @NotNull AudioOutput audioOutput, @NotNull Listener listener, @NotNull Executor listenerExecutor, @NotNull Consumer<AudioFeeder> audioWaker, @NotNull LongSupplier nanoTime) {
        this.source = source;
        this.sink = sink;
        this.listener = listener;
        this.listenerExecutor = listenerExecutor;
        this.audioWaker = audioWaker;
        this.nanoTime = nanoTime;
        this.lastFrameNanos = nanoTime.getAsLong();
        this.lastFrameTime = this.lastFrameNanos;
        this.lastUseNanos = this.lastFrameNanos;
        this.audioFeeder = new AudioFeeder(this, audioOutput);
        this.worker = new PlaybackWorker(this);
    }

    @NotNull
    PlaybackWorker getWorker() {
        return this.worker;
    }

    @NotNull
    AudioFeeder getAudioFeeder() {
        return this.audioFeeder;
    }

    // -------- Commands --------

    void play() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            if (this.isDead() || this.playing) return;
            if (this.ended) this.requestSeek(0L, true);
            this.playing = true;
            this.atStart = false;
            this.pendingSteps = 0;
            this.useDecoders();
        }
        this.wakeAll();
    }

    void pause() {
        synchronized (this.lock) {
            long now = this.nanoTime.getAsLong();
            this.advance(now);
            if (!this.playing) return;
            this.playing = false;
            this.clock.stop(now);
            this.lastUseNanos = now;
            this.updateState();
        }
        this.wakeAll();
    }

    void togglePause() {
        synchronized (this.lock) {
            if (this.playing) {
                this.pause();
            } else {
                this.play();
            }
        }
    }

    void stop() {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.playing = false;
            this.completedCycles = 0;
            if (!this.atStart) this.requestSeek(0L, true);
            this.atStart = true;
            this.updateState();
        }
        this.wakeAll();
    }

    /**
     * @param exact If the picture of exactly this time should get shown, or the key frame before it, which is much faster.
     */
    void seek(long time, boolean exact) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.requestSeek(Math.max(0L, time), exact);
            this.atStart = false;
            this.updateState();
        }
        this.wakeAll();
    }

    void seekBy(long difference) {
        synchronized (this.lock) {
            this.seek(this.getTime() + difference, true);
        }
    }

    void stepForward() {
        synchronized (this.lock) {
            this.pause();
            if (this.isDead() || this.ended) return;
            this.atStart = false;
            this.pendingSteps++;
            this.useDecoders();
            this.applySteps();
        }
        this.wakeAll();
    }

    void setLoop(boolean loop) {
        synchronized (this.lock) {
            this.loop = loop;
        }
        this.wakeAll();
    }

    void setSpeed(double speed) {
        synchronized (this.lock) {
            this.speed = speed;
            this.clock.setSpeed(speed, this.nanoTime.getAsLong());
        }
        this.wakeAll();
    }

    /**
     * Closes the file right away. The threads of the player free everything else as soon as they notice it.
     */
    void close() {
        synchronized (this.lock) {
            if (this.closed) return;
            this.closed = true;
            this.playing = false;
            this.clock.stop(this.nanoTime.getAsLong());
            this.updateState();
        }
        this.source.close();
        this.wakeAll();
    }

    /**
     * Stops playing for good because of a problem.
     */
    void fail(@NotNull Exception problem) {
        synchronized (this.lock) {
            if (this.isDead()) return;
            this.error = problem;
            this.playing = false;
            this.clock.stop(this.nanoTime.getAsLong());
            this.updateState();
            this.addEvent(() -> this.listener.onFailed(problem));
        }
        this.wakeAll();
    }

    private void requestSeek(long time, boolean exact) {
        long now = this.nanoTime.getAsLong();
        if (this.length >= 0L) time = Math.min(time, this.length);
        // The key frames of the seek before can still get shown while dragging a seek bar
        if (exact || !this.fastSeeking) this.picturesOutdated = true;
        this.fastSeeking = !exact;
        this.pendingSeek = new Seek(time, exact);
        this.pendingSteps = 0;
        this.ended = false;
        this.loopStart = 0L;
        this.lastUseNanos = now;
        this.clock.stop(now);
        this.clock.set(time, now);
    }

    /**
     * If the decoders got freed, the picture of the current position has to be there again before anything else can happen.
     */
    private void useDecoders() {
        this.lastUseNanos = this.nanoTime.getAsLong();
        if (this.videoReleased) this.requirePicture();
        this.updateState();
    }

    private void wakeAll() {
        this.source.wakeWaitingReaders();
        this.wakeWorker();
        this.wakeAudio();
    }

    private void wakeWorker() {
        synchronized (this.lock) {
            this.workRequested = true;
            this.lock.notifyAll();
        }
    }

    void wakeAudio() {
        this.audioWaker.accept(this.audioFeeder);
    }

    // -------- Getters --------

    @NotNull
    VideoPlayerState getState() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.state;
        }
    }

    /**
     * If the video plays, or will do so as soon as it can.
     */
    boolean isPlayRequested() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.playing;
        }
    }

    boolean isLooping() {
        synchronized (this.lock) {
            return this.loop;
        }
    }

    double getSpeed() {
        synchronized (this.lock) {
            return this.speed;
        }
    }

    /**
     * Current position in the video.
     */
    long getTime() {
        synchronized (this.lock) {
            long now = this.nanoTime.getAsLong();
            this.advance(now);
            long time = Math.max(0L, this.clock.get(now) - this.loopStart);
            return (this.length >= 0L) ? Math.min(time, this.length) : time;
        }
    }

    /**
     * Position of the picture that is on screen, or -1 if there is none yet.
     */
    long getPictureTime() {
        synchronized (this.lock) {
            return this.shownPosition;
        }
    }

    /**
     * Turns a time of the timeline into a position in the video. Around the end of a loop, the picture on screen can still be the last one of the loop before.
     */
    private long toPosition(long time) {
        long position = time - this.loopStart;
        return (this.length > 0L) ? Math.floorMod(position, this.length) : position;
    }

    /**
     * Returns 0 if it isn't known.
     */
    long getDuration() {
        synchronized (this.lock) {
            if (this.length >= 0L) return this.length;
            MediaInfo info = this.info;
            return (info != null) ? info.duration() : 0L;
        }
    }

    int getCompletedCycles() {
        synchronized (this.lock) {
            this.advance(this.nanoTime.getAsLong());
            return this.completedCycles;
        }
    }

    @Nullable
    Exception getError() {
        return this.error;
    }

    // -------- State, everything here needs the lock --------

    boolean isDead() {
        return this.closed || (this.error != null);
    }

    /**
     * If the clock is allowed to run.
     */
    boolean mayPlay() {
        if (!this.playing || !this.loaded || this.pictureNeeded || (this.pendingSeek != null) || this.isDead()) return false;
        if (this.getPreparationNanos(this.nanoTime.getAsLong()) > 0L) return false;
        if ((this.audioBuffer == null) || this.audioStarted) return true;
        return !this.audioOutdated && (this.audioDrained || (this.audioBuffer.getSize() >= this.audioBuffer.getFrameCount(MIN_START_AUDIO)));
    }

    /**
     * Makes playback wait until the decoder has the picture of the current position and some more after it.
     */
    void requirePicture() {
        this.pictureNeeded = true;
        this.preparingPictures = true;
    }

    /**
     * Has to get called when the picture that got required is there.
     */
    void onPictureReady(long now) {
        this.pictureNeeded = false;
        this.firstPictureNanos = now;
        // From now on, the audio thread can find out how long it has to wait
        if (this.playing) this.wakeAudio();
    }

    /**
     * How long playback waits at most until there are enough pictures, or 0 if it doesn't wait for them. It only depends on the time, so playback also starts when the worker
     * thread is stuck in a slow download.
     */
    long getPreparationNanos(long now) {
        if (!this.preparingPictures || this.pictureNeeded) return 0L;
        return Math.max(0L, (this.startedBefore ? MAX_PREPARATION_NANOS : MAX_FIRST_PREPARATION_NANOS) - (now - this.firstPictureNanos));
    }

    /**
     * Notices when the clock reaches the end of the video. Gets called by everything that looks at the clock, so it doesn't matter which threads are busy.
     */
    void advance(long now) {
        this.stopIfStalled(now);
        if (this.audioBuffer == null) this.updateClockWithoutAudio(now);
        long passedLoops = (this.clock.isRunning() && (this.length >= 0L)) ? ((this.clock.get(now) - this.loopStart) / this.length) : 0L;
        if (passedLoops > 0L) {
            if (this.loop) {
                this.loopStart += passedLoops * this.length;
                this.completedCycles += (int) passedLoops;
                int cycles = this.completedCycles;
                this.addEvent(() -> this.listener.onLooped(cycles));
            } else {
                this.finishPlaying(now);
            }
        }
        this.updateState();
    }

    /**
     * Has to get called once, when the end of the video got found.
     */
    void setLength(long length) {
        this.length = length;
        long now = this.nanoTime.getAsLong();
        long end = this.loopStart + length;
        if (this.clock.get(now) <= end) return;
        // Somebody went to a position behind the end while nobody knew where it is
        this.clock.set(end, now);
        this.markAudioOutdated();
    }

    private void updateClockWithoutAudio(long now) {
        if (this.mayPlay()) {
            this.runClock(now);
        } else {
            this.clock.stop(now);
        }
    }

    /**
     * When a web video doesn't get downloaded fast enough, the picture and the sound have to stop together. There is often still some sound left when the pictures run out, but
     * going on with it would leave out all pictures that come too late.
     */
    private void stopIfStalled(long now) {
        if (!this.clock.isRunning() || this.videoReleased || !this.pictures.isEmpty() || !this.source.isStalled()) return;
        this.requirePicture();
        this.clock.stop(now);
    }

    private void runClock(long now) {
        this.clock.start(now);
        this.startedBefore = true;
        // Nothing may stop the clock again just because there are fewer pictures for a moment
        this.preparingPictures = false;
    }

    private void finishPlaying(long now) {
        this.clock.stop(now);
        this.clock.set(this.loopStart + this.length, now);
        this.playing = false;
        this.ended = true;
        this.completedCycles++;
        this.lastUseNanos = now;
        this.markAudioOutdated();
        this.updateState();
        this.addEvent(this.listener::onEnded);
        this.wakeAudio();
    }

    void updateState() {
        VideoPlayerState oldState = this.state;
        VideoPlayerState newState = this.findState();
        if (newState == oldState) return;
        this.state = newState;
        this.addEvent(() -> this.listener.onStateChanged(oldState, newState));
    }

    @NotNull
    private VideoPlayerState findState() {
        if (this.closed) return VideoPlayerState.CLOSED;
        if (this.error != null) return VideoPlayerState.FAILED;
        if (!this.loaded) return VideoPlayerState.LOADING;
        // Even if everything is there, it takes a moment until the sound card starts and the clock runs
        if (this.playing) return (this.clock.isRunning() || this.mayPlay()) ? VideoPlayerState.PLAYING : VideoPlayerState.BUFFERING;
        if (this.ended) return VideoPlayerState.ENDED;
        return this.atStart ? VideoPlayerState.READY : VideoPlayerState.PAUSED;
    }

    private void addEvent(@NotNull Runnable event) {
        this.events.add(event);
        this.listenerExecutor.execute(this::runNextEvent);
    }

    private void runNextEvent() {
        Runnable event;
        synchronized (this.lock) {
            event = this.events.poll();
        }
        if (event != null) event.run();
    }

    /**
     * Moves to the next picture for every requested step, as far as the pictures are there already.
     */
    void applySteps() {
        while ((this.pendingSteps > 0) && this.loaded && !this.pictureNeeded && (this.pendingSeek == null)) {
            long now = this.nanoTime.getAsLong();
            DecodedPicture picture = this.pictures.findAfter(this.clock.get(now));
            if ((picture == null) || (picture.timestamp > this.getLastVisibleTime())) return;
            this.pendingSteps--;
            this.clock.set(picture.timestamp, now);
            if ((this.length >= 0L) && ((picture.timestamp - this.loopStart) >= this.length)) this.loopStart += this.length;
            this.pictureMissing = true;
            this.markAudioOutdated();
        }
    }

    /**
     * Pictures after this time belong to a next loop that doesn't get played. It can be there anyway, because it gets prepared before the current one ends.
     */
    private long getLastVisibleTime() {
        return ((this.length < 0L) || (this.loop && !this.ended)) ? Long.MAX_VALUE : (this.loopStart + this.length - 1L);
    }

    // -------- Audio, everything here needs the lock --------

    void markAudioOutdated() {
        this.audioOutdated = true;
        this.audioStarted = false;
        this.audioDrained = false;
        this.audioGeneration++;
    }

    int getAudioGeneration() {
        return this.audioGeneration;
    }

    /**
     * If the video doesn't play for so long that everything that costs memory should get freed.
     */
    boolean isIdle(long now) {
        return !this.playing && !this.pictureNeeded && ((now - this.lastUseNanos) >= IDLE_NANOS);
    }

    void startClock(long now) {
        this.runClock(now);
        this.updateState();
    }

    /**
     * There is no audio left, so everything has to wait until there is more.
     */
    void onAudioRanOut(long now) {
        this.audioStarted = false;
        this.clock.stop(now);
        this.updateState();
    }

    // -------- Render thread --------

    /**
     * Shows the picture that belongs to the current time. Has to get called for every frame in which the video is visible.
     */
    void renderFrame() {
        synchronized (this.lock) {
            if (this.isDead()) return;
            long now = this.nanoTime.getAsLong();
            this.lastFrameTime = this.frameTimes.next(now);
            this.lastFrameNanos = now;
            this.advance(now);
            // The worker thread sleeps when the video doesn't play, so it wouldn't notice that somebody wants to see the picture now
            if (this.videoReleased && this.pictureMissing) this.wakeWorker();
            if (!this.uploadPending && (this.findPictureToShow(this.lastFrameTime) == null)) return;
        }
        synchronized (this.pictureLock) {
            DecodedPicture picture;
            boolean staged;
            synchronized (this.lock) {
                if (this.closed) return;
                picture = this.findPictureToShow(this.lastFrameTime);
                staged = picture == this.stagedPicture;
                if (picture != null) {
                    this.pictures.take(picture);
                    this.stagedPicture = null;
                    this.pictureMissing = false;
                    this.uploadPending = true;
                    this.uploadPosition = this.toPosition(picture.timestamp);
                }
                if (!this.uploadPending) return;
            }
            if (picture != null) {
                try {
                    if (!staged) this.sink.stage(picture);
                } finally {
                    picture.release();
                }
            }
            boolean uploaded = this.sink.uploadStaged();
            synchronized (this.lock) {
                this.uploadPending = !uploaded;
                if (uploaded) this.shownPosition = this.uploadPosition;
                this.wakeWorker();
            }
        }
    }

    @Nullable
    private DecodedPicture findPictureToShow(long frameTime) {
        if (this.picturesOutdated) return null;
        long tolerance = 0L;
        if (this.clock.isRunning()) tolerance = Math.min((long) ((this.frameTimes.getInterval() / 1000L) * this.speed), this.pictureInterval) / 4L;
        long time = Math.min(this.clock.get(frameTime), this.getLastVisibleTime() - tolerance);
        DecodedPicture picture = this.pictures.findDue(time, tolerance);
        if ((picture != null) || !this.pictureMissing) return picture;
        // The first picture of a video can come a bit later than the start of the video
        return this.hasPictureToShow() ? this.pictures.getFirst() : null;
    }

    /**
     * If the next picture belongs to a part of the video that gets shown. Needs the lock.
     */
    boolean hasPictureToShow() {
        DecodedPicture first = this.pictures.getFirst();
        return (first != null) && (first.timestamp <= this.getLastVisibleTime());
    }

    /**
     * Returns the picture that will most likely get shown in the next frame, or NULL if there is none or it's in the sink already. Needs the lock.
     */
    @Nullable
    DecodedPicture findPictureToStage(long now) {
        if (this.uploadPending || !this.isVisible(now) || (!this.clock.isRunning() && !this.pictureMissing)) return null;
        DecodedPicture picture = this.findPictureToShow(this.lastFrameTime + this.frameTimes.getInterval());
        if ((picture == null) && !this.picturesOutdated) picture = this.pictures.getFirst();
        return (picture == this.stagedPicture) ? null : picture;
    }

    /**
     * If somebody looked at the video a moment ago. Needs the lock.
     */
    boolean isVisible(long now) {
        return (now - this.lastFrameNanos) < INVISIBLE_NANOS;
    }

    // -------- Waiting of the worker thread --------

    /**
     * Has to get called before looking for work, so nothing that happens after that gets missed.
     */
    void clearWorkRequest() {
        synchronized (this.lock) {
            this.workRequested = false;
        }
    }

    /**
     * Waits until something changes or the time is over.
     */
    void awaitWorkRequest(long nanos) throws InterruptedException {
        synchronized (this.lock) {
            if (!this.workRequested) this.lock.wait(Math.max(1L, nanos / 1_000_000L));
        }
    }

    record Seek(long time, boolean exact) {
    }

    /**
     * Gets called by the listener executor.
     */
    interface Listener {

        void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState);

        /**
         * @param completedCycles How many times the video got played completely.
         */
        void onLooped(int completedCycles);

        void onEnded();

        void onFailed(@NotNull Exception problem);

    }

}
