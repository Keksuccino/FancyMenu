package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.FancyMenu;
import de.keksuccino.fancymenu.util.WebUtils;
import de.keksuccino.fancymenu.util.file.FileUtils;
import de.keksuccino.fancymenu.util.rendering.AspectRatio;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import de.keksuccino.fancymenu.util.threading.FancyMenuThreads;
import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1DecoderWarmUp;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;
import java.io.File;
import java.io.InputStream;
import java.lang.ref.Cleaner;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiConsumer;
import java.util.function.DoubleSupplier;

/**
 * Plays WebM videos with AV1 pictures and Vorbis audio, completely in Java and without any other mod or native library.<br><br>
 *
 * The video gets loaded in the background right after creating the player, which then shows its first picture. {@link #play()} starts it. All methods can get called by any
 * thread, at any time and in any order, except where something else is written: calls while the video still loads get done as soon as it's loaded, only the last one of many
 * seeks counts, and calls after closing the player or after an error do nothing.<br><br>
 *
 * To show the video, render the texture of {@link #getTextureLocation()} and call that method again for every frame. That's all the player needs, there is no tick. It works
 * everywhere, in the GUI and in the world. Without these calls, the video goes on (also its sound, loops and listeners), but its pictures don't get decoded anymore after 2 seconds. They are back in sync shortly after the
 * next call. A player that didn't play for 30 seconds frees its decoders and their memory, and starts them again when they are needed.<br><br>
 *
 * Players have to get closed when nobody needs them anymore. All times are seconds.
 */
public final class VideoPlayer implements Closeable {

    private static final Logger LOGGER = LogManager.getLogger();

    public static final double MIN_SPEED = 0.25D;
    public static final double MAX_SPEED = 2.0D;
    private static final double MICROS_PER_SECOND = 1_000_000.0D;

    /** Closes players that got forgotten, so at least their threads and files don't stay forever. */
    private static final Cleaner CLEANER = Cleaner.create();
    private static final AtomicInteger PLAYER_COUNTER = new AtomicInteger();

    private final PlaybackEngine engine;
    private final VideoTexture texture;
    private final SoundVolume soundVolume;
    private final List<VideoPlayerListener> listeners = new CopyOnWriteArrayList<>();
    /** If somebody asked for the texture since the last frame. */
    private volatile boolean textureRequested;

    /**
     * Plays a local file. The file is open until the player gets closed.
     */
    @NotNull
    public static VideoPlayer local(@NotNull File file) {
        return new VideoPlayer(new LocalSource(file.toPath()), file.getPath());
    }

    /**
     * Plays a video from a resource pack or mod.
     */
    @NotNull
    public static VideoPlayer location(@NotNull ResourceLocation location) {
        Objects.requireNonNull(location);
        return new VideoPlayer(new StreamSource(() -> Minecraft.getInstance().getResourceManager().open(location), getTempDirectory(), false), location.toString());
    }

    /**
     * Plays a video from the internet. It starts as soon as enough of it is downloaded.
     */
    @NotNull
    public static VideoPlayer web(@NotNull String url) {
        Objects.requireNonNull(url);
        return new VideoPlayer(new StreamSource(() -> WebUtils.openResourceStreamOrThrow(url, WebUtils.WebResourceType.VIDEO), getTempDirectory(), true), url);
    }

    /**
     * Plays a video from a stream, which gets closed by the player.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer of(@NotNull InputStream in, @NotNull String name) {
        Objects.requireNonNull(in);
        return new VideoPlayer(new StreamSource(new StreamSource.OpenStream(in), getTempDirectory(), false), name);
    }

    /**
     * Plays a video from any other source, which gets closed by the player.
     *
     * @param name Only for log messages.
     */
    @NotNull
    public static VideoPlayer of(@NotNull ByteSource source, @NotNull String name) {
        return new VideoPlayer(new SharedSource(Objects.requireNonNull(source)), name);
    }

    /**
     * Makes the first video start faster and smoother, especially on slow computers. It needs a few seconds of CPU time in the background, so it should only get called when a
     * video will most likely get played soon, for example while the game still loads. Calling it again does nothing.
     */
    public static void warmUp() {
        Av1DecoderWarmUp.start();
    }

    @NotNull
    private static Path getTempDirectory() {
        return FileUtils.createDirectory(new File(FancyMenu.TEMP_DATA_DIR, "/videos")).toPath();
    }

    private VideoPlayer(@NotNull MediaSource source, @NotNull String name) {
        this.texture = new VideoTexture("fancymenu_video_" + PLAYER_COUNTER.incrementAndGet());
        this.soundVolume = new SoundVolume();
        // The threads only know the engine and not the player, otherwise forgotten players would never get garbage collected
        PlaybackEngine engine = new PlaybackEngine(source, new TextureSink(this.texture), new OpenAlAudioOutput(this.soundVolume), new ListenerCaller(new WeakReference<>(this), name), VideoPlayer::runOnClientThread, AudioThread.INSTANCE::wake, System::nanoTime);
        this.engine = engine;
        CLEANER.register(this, engine::close);
        VideoPlayerUpdater.add(this);
        FancyMenuThreads.startDaemonThread(() -> engine.getWorker().run(), "VideoPlayer");
    }

    private static void runOnClientThread(@NotNull Runnable task) {
        MainThreadTaskExecutor.executeInMainThread(task, MainThreadTaskExecutor.ExecuteTiming.PRE_CLIENT_TICK);
    }

    // -------- Controls --------

    /**
     * Starts the video or goes on after a pause. Starts again from the beginning if the video ended.
     */
    public void play() {
        this.engine.play();
    }

    public void pause() {
        this.engine.pause();
    }

    public void togglePause() {
        this.engine.togglePause();
    }

    /**
     * Stops the video, goes back to its start and resets {@link #getCompletedPlayCycles()}.
     */
    public void stop() {
        this.engine.stop();
    }

    /**
     * Goes to exactly the given time. Can take a moment if the last key frame is far away.
     */
    public void seek(double seconds) {
        this.engine.seek(toMicros(seconds), true);
    }

    /**
     * Goes to the last key frame before the given time, which is much faster than {@link #seek(double)}. Good for dragging a seek bar.
     */
    public void seekFast(double seconds) {
        this.engine.seek(toMicros(seconds), false);
    }

    /**
     * Goes forward by the given time, or back if it's negative.
     */
    public void seekBy(double seconds) {
        this.engine.seekBy(toMicros(seconds));
    }

    /**
     * Shows the next picture. Pauses the video if it plays.
     */
    public void stepForward() {
        this.engine.stepForward();
    }

    /**
     * Also changes the pitch of the sound.
     *
     * @param speed {@link #MIN_SPEED} to {@link #MAX_SPEED}, 1 is normal.
     */
    public void setSpeed(double speed) {
        this.engine.setSpeed(Double.isNaN(speed) ? 1.0D : Math.max(MIN_SPEED, Math.min(MAX_SPEED, speed)));
    }

    public double getSpeed() {
        return this.engine.getSpeed();
    }

    public void setLooping(boolean looping) {
        this.engine.setLoop(looping);
    }

    public boolean isLooping() {
        return this.engine.isLooping();
    }

    /**
     * The volume settings of Minecraft get applied on top of this, see {@link #setSoundSource(SoundSource)}.
     *
     * @param volume 0 to 1.
     */
    public void setVolume(float volume) {
        this.soundVolume.volume = Float.isNaN(volume) ? 1.0F : Math.max(0.0F, Math.min(1.0F, volume));
    }

    public float getVolume() {
        return this.soundVolume.volume;
    }

    /**
     * Doesn't change the volume that got set.
     */
    public void setMuted(boolean muted) {
        this.soundVolume.muted = muted;
    }

    public boolean isMuted() {
        return this.soundVolume.muted;
    }

    /**
     * Which volume setting of Minecraft gets used for the sound of the video, additionally to the master volume.
     */
    public void setSoundSource(@NotNull SoundSource soundSource) {
        this.soundVolume.soundSource = Objects.requireNonNull(soundSource);
    }

    @NotNull
    public SoundSource getSoundSource() {
        return this.soundVolume.soundSource;
    }

    // -------- Playback --------

    @NotNull
    public VideoPlayerState getState() {
        return this.engine.getState();
    }

    /**
     * If the video plays or will do so as soon as it's loaded.
     */
    public boolean isPlaying() {
        return this.engine.isPlayRequested();
    }

    /**
     * How many times the video got played completely since it got stopped the last time. Loops count too.
     */
    public int getCompletedPlayCycles() {
        return this.engine.getCompletedCycles();
    }

    public double getCurrentTime() {
        return this.engine.getTime() / MICROS_PER_SECOND;
    }

    /**
     * Time of the picture that is on screen, or -1 if there is none yet. That's how to find out if the pictures keep up with {@link #getCurrentTime()}.
     */
    public double getPictureTime() {
        long time = this.engine.getPictureTime();
        return (time >= 0L) ? (time / MICROS_PER_SECOND) : -1.0D;
    }

    /**
     * Returns 0 as long as the duration isn't known. A few videos only tell it once they got played to their end.
     */
    public double getDuration() {
        return this.engine.getDuration() / MICROS_PER_SECOND;
    }

    // -------- Video --------

    /**
     * If the size and everything else about the video is known.
     */
    public boolean isLoaded() {
        MediaInfo info = this.engine.info;
        // A few files don't tell their size, so it's only known once the first picture is there
        return (info != null) && (info.width() > 0) && (info.height() > 0);
    }

    /**
     * Returns 0 as long as the video isn't loaded.
     */
    public int getWidth() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.width() : 0;
    }

    /**
     * Returns 0 as long as the video isn't loaded.
     */
    public int getHeight() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.height() : 0;
    }

    /**
     * Returns 1:1 as long as the video isn't loaded.
     */
    @NotNull
    public AspectRatio getAspectRatio() {
        MediaInfo info = this.engine.info;
        return ((info != null) && (info.width() > 0) && (info.height() > 0)) ? new AspectRatio(info.width(), info.height()) : new AspectRatio(10, 10);
    }

    /**
     * Returns 0 if it isn't known, or if the video has no fixed frame rate.
     */
    public double getFramesPerSecond() {
        MediaInfo info = this.engine.info;
        return (info != null) ? info.framesPerSecond() : 0.0D;
    }

    /**
     * If the video has audio that can get played, see {@link #getAudioProblem()}.
     */
    public boolean hasAudio() {
        MediaInfo info = this.engine.info;
        return (info != null) && info.hasAudio();
    }

    /**
     * Tells why the video plays without sound even though it has some, or NULL if everything is fine.
     */
    @Nullable
    public Component getAudioProblem() {
        MediaInfo info = this.engine.info;
        VideoFormatException problem = (info != null) ? info.audioProblem() : null;
        return (problem != null) ? VideoErrorMessages.get(problem) : null;
    }

    /**
     * Tells why the video can't get played, or NULL if there was no error. It's a {@link VideoFormatException} if something is wrong with the video itself.
     */
    @Nullable
    public Exception getError() {
        return this.engine.getError();
    }

    /**
     * Like {@link #getError()}, but as a text for the user.
     */
    @Nullable
    public Component getErrorMessage() {
        Exception error = this.engine.getError();
        return (error != null) ? VideoErrorMessages.get(error) : null;
    }

    /**
     * Returns the location of the texture that shows the video, which is always the same until the player gets closed. The texture is transparent until the first picture is
     * there.<br>
     * Has to get called for every frame that shows the video, no matter where, because that's how the player knows that somebody watches. The picture changes right before the
     * game renders the next frame.
     */
    @NotNull
    public ResourceLocation getTextureLocation() {
        // The texture doesn't exist anymore then, and Minecraft would search a file for it
        if (this.engine.closed) return RenderableResource.FULLY_TRANSPARENT_TEXTURE;
        this.textureRequested = true;
        return this.texture.getLocation();
    }

    /**
     * Shows the current picture if the last frame showed the video. Only for {@link VideoPlayerUpdater}.
     */
    void updateTexture() {
        if (!this.textureRequested) return;
        this.textureRequested = false;
        try {
            this.engine.renderFrame();
        } catch (RuntimeException ex) {
            // For example, the GPU has no memory left for the texture. That's no reason to crash the game
            this.engine.fail(ex);
        }
    }

    // -------- Listeners --------

    /**
     * Players keep their listeners alive, but listeners don't keep players alive.
     */
    public void addListener(@NotNull VideoPlayerListener listener) {
        this.listeners.add(Objects.requireNonNull(listener));
    }

    public void removeListener(@NotNull VideoPlayerListener listener) {
        this.listeners.remove(listener);
    }

    /**
     * Closes the file of the video right away, so it can get moved or deleted. Everything else gets freed in the background.
     */
    @Override
    public void close() {
        this.engine.close();
    }

    /**
     * Like {@link #close()}, but the memory of the window isn't used anymore as soon as this returns. Only for the render thread.
     */
    void closeNow() {
        this.engine.close();
        this.texture.closeNow();
    }

    public boolean isClosed() {
        return this.engine.closed;
    }

    private static long toMicros(double seconds) {
        // Rounding turns NaN into 0. The limits are far away from an overflow
        return Math.round(Math.max(-1.0E15D, Math.min(1.0E15D, seconds * MICROS_PER_SECOND)));
    }

    private record TextureSink(@NotNull VideoTexture texture) implements PictureSink {

        @Override
        public void stage(@NotNull DecodedPicture picture) {
            this.texture.stage(picture);
        }

        @Override
        public boolean uploadStaged() {
            return this.texture.uploadStaged();
        }

        @Override
        public void close() {
            this.texture.close();
        }

    }

    private record ListenerCaller(@NotNull WeakReference<VideoPlayer> player, @NotNull String videoName) implements PlaybackEngine.Listener {

        private void call(@NotNull BiConsumer<VideoPlayer, VideoPlayerListener> event) {
            VideoPlayer player = this.player.get();
            if (player == null) return;
            for (VideoPlayerListener listener : player.listeners) event.accept(player, listener);
        }

        @Override
        public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
            this.call((player, listener) -> listener.onStateChanged(player, oldState, newState));
        }

        @Override
        public void onLooped(int completedCycles) {
            this.call((player, listener) -> listener.onLooped(player, completedCycles));
        }

        @Override
        public void onEnded() {
            this.call((player, listener) -> listener.onEnded(player));
        }

        @Override
        public void onFailed(@NotNull Exception problem) {
            // The game doesn't run this anymore while it shuts down, which cancels web videos that still get loaded, so that doesn't get logged as an error
            LOGGER.error("[FANCYMENU] Failed to play video: {}", this.videoName, problem);
        }

    }

    /**
     * The volume of the player together with the volume settings of Minecraft. The audio thread asks for it all the time, so changes are audible right away.
     */
    private static final class SoundVolume implements DoubleSupplier {

        private volatile float volume = 1.0F;
        private volatile boolean muted;
        private volatile SoundSource soundSource = SoundSource.MASTER;

        @Override
        public double getAsDouble() {
            if (this.muted) return 0.0D;
            double factor = Minecraft.getInstance().options.getSoundSourceVolume(SoundSource.MASTER);
            SoundSource soundSource = this.soundSource;
            if (soundSource != SoundSource.MASTER) factor *= Minecraft.getInstance().options.getSoundSourceVolume(soundSource);
            return this.volume * factor;
        }

    }

}
