package de.keksuccino.fancymenu.util.video.preview;

import de.keksuccino.fancymenu.util.ScreenUtils;
import de.keksuccino.fancymenu.util.preview.AbstractPreview;
import de.keksuccino.fancymenu.util.preview.PreviewEnvironment;
import de.keksuccino.fancymenu.util.rendering.AspectRatio;
import de.keksuccino.fancymenu.util.resource.RenderableResource;
import de.keksuccino.fancymenu.util.video.player.VideoPlayer;
import de.keksuccino.fancymenu.util.video.player.VideoPlayerState;
import de.keksuccino.fancymenu.util.video.preview.VideoPreviewConfig.Action;
import de.keksuccino.fancymenu.util.video.preview.VideoPreviewConfig.ActionType;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;

/**
 * Dev-only preview of the video player for off-screen test clients, documented in TESTING_GUIDELINES.md in the project root.<br>
 * It opens a video on a plain screen or in a test world, controls the player at given times and checks what it does, takes screenshots, measures how well the video keeps up,
 * closes it, checks that its threads end, and stops the game.
 */
public final class VideoPreview extends AbstractPreview {

    private static final String NAME = "video preview";
    /** Creating the test world and downloading a video can take long. */
    private static final int START_TIMEOUT_TICKS = 120 * TICKS_PER_SECOND;
    /** The threads of the decoder end 10 seconds after the last video got closed. */
    private static final int CLOSE_TIMEOUT_TICKS = 15 * TICKS_PER_SECOND;
    private static final int CHECK_TIMEOUT_TICKS = 5 * TICKS_PER_SECOND;
    private static final int RELOAD_TIMEOUT_TICKS = 60 * TICKS_PER_SECOND;
    /** Between two pictures, plus the time the player needs to show the first one. */
    private static final double MAX_PICTURE_DISTANCE = 0.15D;

    private final VideoPreviewConfig config;
    private final VideoPreviewLog log = new VideoPreviewLog();
    @Nullable
    private final VideoPreviewWorld world;
    @Nullable
    private VideoPlayer player;
    /** File name of the current video. */
    private String videoName = "";
    private VideoPreviewStats stats = new VideoPreviewStats();
    private long openedNanos;
    private int nextAction = 0;
    @Nullable
    private ActionCheck actionCheck;
    private long heapBefore;
    private long maxHeap;
    private int closingTicks = 0;

    private VideoPreview(@NotNull VideoPreviewConfig config) {
        super(NAME, config.settings(), START_TIMEOUT_TICKS);
        this.config = config;
        this.world = config.inWorld() ? new VideoPreviewWorld(this) : null;
    }

    /**
     * Starts the preview if its environment variable is set and this is an off-screen test client.
     */
    public static void startIfRequested() {
        if (VideoPreviewConfig.isRequested(System::getenv)) start(NAME, () -> new VideoPreview(VideoPreviewConfig.read(System::getenv)));
    }

    @Override
    protected boolean open(@NotNull Minecraft minecraft) {
        this.applyGuiScale(minecraft);
        minecraft.options.enableVsync().set(false);
        if (this.world != null) {
            this.world.create(minecraft);
        } else {
            this.openScreen();
        }
        this.pass(NAME + " setup", "video=" + this.config.video() + " place=" + (this.config.inWorld() ? "world" : "gui") + " graphics=" + VideoPreviewLog.describeGraphics());
        return true;
    }

    private void openScreen() {
        ScreenUtils.setScreen(new VideoPreviewScreen(this, this.config.backgroundColor()));
    }

    @Override
    protected boolean hasStarted(@NotNull Minecraft minecraft) {
        if (this.player == null) {
            if ((this.world != null) && !this.world.prepare(minecraft)) return false;
            this.log.startListening();
            this.heapBefore = getUsedHeap(true);
            this.openVideo(this.config.video());
        }
        return this.isVideoOpened();
    }

    @Override
    @NotNull
    protected String describeMissingStart() {
        return (this.player == null) ? "the test world didn't get ready" : ("the video didn't get loaded: " + this.describePlayer());
    }

    private void openVideo(@NotNull String video) {
        if (this.player != null) this.player.close();
        this.stats.interrupt();
        this.openedNanos = System.nanoTime();
        this.videoName = video.substring(video.lastIndexOf('/') + 1);
        if (video.startsWith("http://") || video.startsWith("https://")) {
            this.player = VideoPlayer.web(video);
        } else if (new File(video).isAbsolute()) {
            this.player = VideoPlayer.local(new File(video));
        } else {
            ResourceLocation location = ResourceLocation.tryParse(video);
            if (location == null) throw new IllegalArgumentException("Not an absolute path, URL or resource location: " + video);
            this.player = VideoPlayer.location(location);
        }
    }

    /**
     * Logs what is known about the video as soon as its first picture is there.
     */
    private boolean isVideoOpened() {
        VideoPlayer player = this.requirePlayer();
        if (player.getState() == VideoPlayerState.LOADING) return false;
        Component problem = this.getProblem();
        String details = String.format(Locale.ROOT, "%dx%d fps=%.3f duration=%.3fs audio=%s%s, opened after %d ms", player.getWidth(), player.getHeight(), player.getFramesPerSecond(), player.getDuration(), player.hasAudio() ? "yes" : "no", (problem != null) ? (" problem='" + problem.getString() + "'") : "", (System.nanoTime() - this.openedNanos) / 1_000_000L);
        this.check("video", player.getState() != VideoPlayerState.FAILED, details);
        return true;
    }

    @Override
    protected boolean run(@NotNull Minecraft minecraft, float seconds) {
        this.maxHeap = Math.max(this.maxHeap, getUsedHeap(false));
        this.log.checkOpenGl();
        this.updateActionCheck();
        List<Action> actions = this.config.actions();
        while ((this.nextAction < actions.size()) && (actions.get(this.nextAction).seconds() <= seconds)) {
            Action action = actions.get(this.nextAction++);
            this.stats.interrupt();
            if (action.type() == ActionType.QUIT) {
                this.logPlayback();
                this.logProblems();
                this.pass("quit", this.describePlayer());
                this.endRun();
                return false;
            }
            this.runAction(minecraft, action);
        }
        return (this.nextAction >= actions.size()) && (this.actionCheck == null);
    }

    private void runAction(@NotNull Minecraft minecraft, @NotNull Action action) {
        if (this.actionCheck != null) this.pass(this.actionCheck.name, "not checked, because the next action came right after it");
        VideoPlayer player = this.requirePlayer();
        this.actionCheck = null;
        String before = this.describePlayer();
        double timeBefore = player.getCurrentTime();
        double pictureBefore = player.getPictureTime();
        VideoPlayerState stateBefore = player.getState();
        switch (action.type()) {
            case PLAY -> {
                player.play();
                this.checkAction(action, before, 0, () -> (player.getState() == VideoPlayerState.PLAYING) && (player.getCurrentTime() != timeBefore));
            }
            case PAUSE -> {
                player.pause();
                double pausedTime = player.getCurrentTime();
                this.checkAction(action, before, 5, () -> (player.getState() == VideoPlayerState.PAUSED) && (player.getCurrentTime() == pausedTime));
            }
            case STOP -> {
                player.stop();
                this.checkAction(action, before, 5, () -> (player.getState() == VideoPlayerState.READY) && (player.getCurrentTime() == 0.0D) && this.isPictureOfCurrentTime());
            }
            case SEEK -> {
                player.seek(action.number());
                long start = System.nanoTime();
                double target = Math.min(action.number(), player.getDuration());
                this.checkAction(action, before, 0, () -> this.isPictureOfCurrentTime() && (player.getCurrentTime() >= target) && ((player.getCurrentTime() - target) <= (((System.nanoTime() - start) / 1_000_000_000.0D) * player.getSpeed())));
            }
            case SEEK_FAST -> {
                player.seekFast(action.number());
                double target = action.number();
                long start = System.nanoTime();
                this.checkAction(action, before, 0, () -> this.isPictureOfCurrentTime() && (player.getPictureTime() <= (target + ((System.nanoTime() - start) / 1_000_000_000.0D))));
            }
            case STEP -> {
                player.stepForward();
                this.checkAction(action, before, 0, () -> (player.getState() == VideoPlayerState.PAUSED) && (player.getPictureTime() > pictureBefore) && (player.getPictureTime() == player.getCurrentTime()));
            }
            case SPEED -> {
                player.setSpeed(action.number());
                long start = System.nanoTime();
                double startTime = player.getCurrentTime();
                this.checkAction(action, before, TICKS_PER_SECOND, () -> {
                    double measured = (player.getCurrentTime() - startTime) / ((System.nanoTime() - start) / 1_000_000_000.0D);
                    return (player.getSpeed() == action.number()) && ((stateBefore != VideoPlayerState.PLAYING) || (Math.abs(measured - action.number()) < 0.05D));
                });
            }
            case VOLUME -> {
                player.setVolume((float) action.number());
                this.checkAction(action, before, 0, () -> player.getVolume() == (float) action.number());
            }
            case LOOP -> {
                player.setLooping(action.isTrue());
                this.checkAction(action, before, 0, () -> player.isLooping() == action.isTrue());
            }
            case MUTE -> {
                player.setMuted(action.isTrue());
                this.checkAction(action, before, 0, () -> player.isMuted() == action.isTrue());
            }
            case CLOSE -> {
                player.close();
                this.checkAction(action, before, 0, () -> player.getState() == VideoPlayerState.CLOSED);
            }
            case OPEN -> {
                this.openVideo(action.argument());
                this.actionCheck = new ActionCheck(action.toString(), before, 0, RELOAD_TIMEOUT_TICKS, this::isVideoOpened);
            }
            case RELOAD_RESOURCES -> {
                CompletableFuture<Void> reload = minecraft.reloadResourcePacks();
                this.actionCheck = new ActionCheck(action.toString(), before, 0, RELOAD_TIMEOUT_TICKS, () -> reload.isDone() && !isOverlayOpen(minecraft) && (player.getState() == stateBefore));
            }
            case RELOAD_SOUNDS -> {
                minecraft.getSoundManager().reload();
                this.checkAction(action, before, 10, () -> (player.getState() == stateBefore) && ((stateBefore != VideoPlayerState.PLAYING) || (player.getCurrentTime() != timeBefore)));
            }
            case RESIZE -> {
                int[] size = PreviewEnvironment.parseSize(action.argument(), VideoPreviewConfig.ENV_ACTIONS);
                this.resizeWindow(minecraft, size[0], size[1]);
                this.checkAction(action, before, 0, () -> this.hasWindowSize(minecraft, size[0], size[1]));
            }
            case CAMERA -> {
                if (this.world != null) this.world.moveCamera(minecraft, action.argument());
                this.checkAction(action, before, 0, () -> this.world != null);
            }
            case TIME -> {
                if (this.world != null) this.world.setTime(minecraft, action.argument());
                this.checkAction(action, before, 0, () -> this.world != null);
            }
            case SCREEN -> {
                if (action.isTrue()) {
                    this.openScreen();
                } else if (this.world != null) {
                    ScreenUtils.setScreen(null);
                }
                this.checkAction(action, before, 0, () -> (this.world != null) && ((ScreenUtils.getScreen() instanceof VideoPreviewScreen) == action.isTrue()));
            }
            case QUIT -> throw new IllegalStateException();
        }
        this.updateActionCheck();
    }

    /**
     * Logs what an action did as soon as the condition is true.
     *
     * @param waitTicks How long to wait before looking at the condition for the first time.
     */
    private void checkAction(@NotNull Action action, @NotNull String before, int waitTicks, @NotNull BooleanSupplier condition) {
        this.actionCheck = new ActionCheck(action.toString(), before, waitTicks, CHECK_TIMEOUT_TICKS, condition);
    }

    private void updateActionCheck() {
        ActionCheck check = this.actionCheck;
        if ((check == null) || (check.ticks++ < check.waitTicks)) return;
        boolean passed = check.condition.getAsBoolean();
        if (!passed && (check.ticks < check.timeoutTicks)) return;
        this.actionCheck = null;
        this.check(check.name, passed, check.before + " -> " + this.describePlayer() + " after " + ((System.nanoTime() - check.startNanos) / 1_000_000L) + " ms");
    }

    /**
     * If the player doesn't wait for anything and shows the picture that belongs to its time.
     */
    private boolean isPictureOfCurrentTime() {
        VideoPlayer player = this.requirePlayer();
        VideoPlayerState state = player.getState();
        if ((state == VideoPlayerState.BUFFERING) || (state == VideoPlayerState.LOADING)) return false;
        double distance = player.getCurrentTime() - player.getPictureTime();
        return (player.getPictureTime() >= 0.0D) && (distance >= -0.02D) && (distance <= MAX_PICTURE_DISTANCE);
    }

    /**
     * Measures how well the video played, closes it and waits until its threads are gone.
     */
    @Override
    protected boolean finishRun(@NotNull Minecraft minecraft) {
        if (this.closingTicks++ == 0) {
            this.logPlayback();
            this.requirePlayer().close();
        }
        List<String> threads = getVideoThreads();
        if (!threads.isEmpty() && (this.closingTicks < CLOSE_TIMEOUT_TICKS)) return false;
        this.check("threads after closing", threads.isEmpty(), threads.size() + " " + threads + " after " + (this.closingTicks / TICKS_PER_SECOND) + " s");
        this.pass("heap", "before the video=" + this.heapBefore + " MB, maximum=" + this.maxHeap + " MB (with garbage), after closing=" + getUsedHeap(true) + " MB");
        this.logProblems();
        return true;
    }

    private void logPlayback() {
        this.check("playback", this.stats.isGood(), this.stats.describePictures());
        this.pass("frames", this.stats.describeFrames());
    }

    private void logProblems() {
        this.check("graphics errors", this.log.getGraphicsProblems().isEmpty(), this.log.getGraphicsProblems().toString());
        this.check("errors in the log", this.log.getErrors().isEmpty(), this.log.getErrors().toString());
    }

    @Override
    protected void onStop() {
        this.log.stopListening();
    }

    @Override
    @NotNull
    protected String describeShot() {
        return this.videoName + " " + this.describePlayer();
    }

    @NotNull
    String describePosition() {
        VideoPlayer player = this.player;
        if (player == null) return "no video";
        return String.format(Locale.ROOT, "%s %.3f / %.3f s", player.getState(), player.getCurrentTime(), player.getDuration());
    }

    /**
     * Also tells the time of the picture on screen. While a frame gets put together, that can still be the picture of the frame before, so this is only right between frames.
     */
    @NotNull
    private String describePlayer() {
        return this.describePosition() + String.format(Locale.ROOT, ", picture %.3f s", this.requirePlayer().getPictureTime());
    }

    /**
     * Why there is no picture or no sound, or NULL if everything is fine.
     */
    @Nullable
    Component getProblem() {
        VideoPlayer player = this.player;
        if (player == null) return null;
        Component error = player.getErrorMessage();
        return (error != null) ? error : player.getAudioProblem();
    }

    @NotNull
    AspectRatio getAspectRatio() {
        return (this.player != null) ? this.player.getAspectRatio() : new AspectRatio(16, 9);
    }

    /**
     * The texture of the video. Has to get called for every frame that shows it, because that's also when the measurements happen.
     */
    @NotNull
    ResourceLocation getTextureForFrame() {
        if (this.player == null) return RenderableResource.FULLY_TRANSPARENT_TEXTURE;
        this.stats.onFrame(this.player);
        return this.player.getTextureLocation();
    }

    @NotNull
    private VideoPlayer requirePlayer() {
        if (this.player == null) throw new IllegalStateException("There is no video");
        return this.player;
    }

    @NotNull
    private static List<String> getVideoThreads() {
        return Thread.getAllStackTraces().keySet().stream().map(Thread::getName).filter(name -> name.startsWith("FancyMenu-Video")).sorted().toList();
    }

    /**
     * @param collectGarbage Only counts what is really in use, but the game stands still for a moment.
     * @return Megabytes.
     */
    private static long getUsedHeap(boolean collectGarbage) {
        if (collectGarbage) System.gc();
        return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / (1024L * 1024L);
    }

    private static final class ActionCheck {

        private final String name;
        private final String before;
        private final int waitTicks;
        private final int timeoutTicks;
        private final BooleanSupplier condition;
        private final long startNanos = System.nanoTime();
        private int ticks = 0;

        private ActionCheck(@NotNull String name, @NotNull String before, int waitTicks, int timeoutTicks, @NotNull BooleanSupplier condition) {
            this.name = name;
            this.before = before;
            this.waitTicks = waitTicks;
            this.timeoutTicks = timeoutTicks;
            this.condition = condition;
        }

    }

}
