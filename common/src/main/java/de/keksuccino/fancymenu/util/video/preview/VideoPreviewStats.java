package de.keksuccino.fancymenu.util.video.preview;

import de.keksuccino.fancymenu.util.rendering.RenderFrameCounter;
import de.keksuccino.fancymenu.util.video.player.VideoPlayer;
import de.keksuccino.fancymenu.util.video.player.VideoPlayerState;
import de.keksuccino.fancymenu.util.video.player.VideoPlayerUpdater;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Measures how well a video keeps up while it plays. It looks at the player in every frame that shows the video, so it knows when each picture appeared.
 */
final class VideoPreviewStats {

    /** More bad pictures than this aren't normal anymore. */
    private static final double MAX_BAD_PICTURES = 0.02D;
    /** How far the picture may be away from the clock when measuring starts, in seconds. */
    private static final double MAX_START_DIFFERENCE = 0.15D;
    /** If the picture doesn't come closer to the clock in that many frames, the video doesn't keep up, so measuring starts anyway. */
    private static final int MAX_CATCH_UP_FRAMES = 60;

    private final Samples frameTimes = new Samples();
    private final Samples updateTimes = new Samples();
    private long lastFrame = Long.MIN_VALUE;
    private long lastFrameNanos;
    /**
     * In how many frames in a row the video played, without anything that changed its position. The first one can still have the picture from before a change, or from before the
     * video was invisible, so it's no good to compare with.
     */
    private int steadyFrames;
    /** How many frames ago the video started to play, as long as its picture is still far behind. That's normal after a seek, or when the video was invisible for a while. */
    private int catchUpFrames;
    private double lastTime;
    private double lastPictureTime = -1.0D;
    private int shown;
    private int skipped;
    private int skippedByGame;
    private int late;
    private double maxDifference;
    /** New pictures in every second since the first frame, which shows if only the start was slow. */
    private final List<Integer> picturesPerSecond = new ArrayList<>();
    private long firstFrameNanos;

    /**
     * Has to get called for every frame that shows the video. More calls in the same frame do nothing.
     */
    void onFrame(@NotNull VideoPlayer player) {
        long frame = RenderFrameCounter.getFrame();
        if (frame == this.lastFrame) return;
        long now = System.nanoTime();
        boolean consecutive = frame == (this.lastFrame + 1L);
        if (consecutive) this.frameTimes.add(now - this.lastFrameNanos);
        if (this.picturesPerSecond.isEmpty()) this.firstFrameNanos = now;
        int second = (int) ((now - this.firstFrameNanos) / 1_000_000_000L);
        while (this.picturesPerSecond.size() <= second) this.picturesPerSecond.add(0);
        this.updateTimes.add(VideoPlayerUpdater.getUpdateDurationNanos());
        // The player picks the picture at the start of the frame. Depending on the Minecraft version, screens and the world get put together before or after that, so the time of
        // the last frame start is the only one that fits to the picture in every version
        double time = player.getCurrentTime() - (((now - VideoPlayerUpdater.getUpdateStartNanos()) / 1_000_000_000.0D) * player.getSpeed());
        double pictureTime = player.getPictureTime();
        boolean playing = (player.getState() == VideoPlayerState.PLAYING) && (pictureTime >= 0.0D);
        if (pictureTime != this.lastPictureTime) this.picturesPerSecond.set(second, this.picturesPerSecond.get(second) + 1);
        if (!playing || !consecutive) {
            this.interrupt();
        } else if ((this.steadyFrames == 0) && (this.catchUpFrames < MAX_CATCH_UP_FRAMES) && (Math.abs(getDistance(pictureTime, time, player.getDuration())) > MAX_START_DIFFERENCE)) {
            this.catchUpFrames++;
        } else {
            if (this.steadyFrames >= 2) this.compare(player, time, pictureTime);
            this.steadyFrames++;
        }
        this.lastFrame = frame;
        this.lastFrameNanos = now;
        this.lastTime = time;
        this.lastPictureTime = pictureTime;
    }

    private void compare(@NotNull VideoPlayer player, double time, double pictureTime) {
        double duration = player.getDuration();
        this.maxDifference = Math.max(this.maxDifference, Math.abs(getDistance(pictureTime, time, duration)));
        if (pictureTime == this.lastPictureTime) return;
        this.shown++;
        double frameLength = getDistance(this.lastTime, time, duration);
        // The picture should have been there one frame earlier already. The player itself has a tolerance of up to half a frame
        if (getDistance(pictureTime, this.lastTime, duration) > (frameLength / 2.0D)) this.late++;
        double framesPerSecond = player.getFramesPerSecond();
        int missing = (int) Math.round(getDistance(this.lastPictureTime, pictureTime, duration) * framesPerSecond) - 1;
        if (missing <= 0) return;
        this.skipped += missing;
        // When the game renders fewer frames than the video has pictures, nobody can show all of them
        this.skippedByGame += Math.min(missing, Math.max(0, (int) Math.round(frameLength * framesPerSecond) - 1));
    }

    /**
     * Seconds between two positions of a video that maybe started again from the beginning in between.
     */
    private static double getDistance(double from, double to, double duration) {
        double distance = to - from;
        if (distance < (-duration / 2.0D)) return distance + duration;
        return (distance > (duration / 2.0D)) ? (distance - duration) : distance;
    }

    /**
     * Has to get called when something changes the position or the speed of the video, because the next picture isn't the one after the last one then.
     */
    void interrupt() {
        this.steadyFrames = 0;
        this.catchUpFrames = 0;
    }

    boolean isGood() {
        return (this.late + (this.skipped - this.skippedByGame)) <= Math.ceil(this.shown * MAX_BAD_PICTURES);
    }

    @NotNull
    String describePictures() {
        return String.format(Locale.ROOT, "shown=%d skipped=%d (%d of them because of the frame rate of the game) late=%d, largest difference between clock and picture=%.1f ms, pictures per second=%s", this.shown, this.skipped, this.skippedByGame, this.late, this.maxDifference * 1000.0D, this.picturesPerSecond);
    }

    @NotNull
    String describeFrames() {
        double average = this.frameTimes.getAverage();
        return String.format(Locale.ROOT, "frames=%d fps=%.1f, slowest 1%% of the frames=%.2f ms, video on the render thread per frame: average=%.3f ms 99%%=%.3f ms max=%.3f ms", this.frameTimes.count, (average > 0.0D) ? (1000.0D / average) : 0.0D, this.frameTimes.getPercentile(0.99D), this.updateTimes.getAverage(), this.updateTimes.getPercentile(0.99D), this.updateTimes.getPercentile(1.0D));
    }

    /**
     * Many measured times in nanoseconds. All results are milliseconds.
     */
    private static final class Samples {

        private long[] values = new long[4096];
        private int count;

        private void add(long value) {
            if (this.count == this.values.length) this.values = Arrays.copyOf(this.values, this.count * 2);
            this.values[this.count++] = value;
        }

        private double getAverage() {
            return Arrays.stream(this.values, 0, this.count).average().orElse(0.0D) / 1_000_000.0D;
        }

        private double getPercentile(double percentile) {
            if (this.count == 0) return 0.0D;
            long[] sorted = Arrays.copyOf(this.values, this.count);
            Arrays.sort(sorted);
            return sorted[(int) Math.ceil((this.count - 1) * percentile)] / 1_000_000.0D;
        }

    }

}
