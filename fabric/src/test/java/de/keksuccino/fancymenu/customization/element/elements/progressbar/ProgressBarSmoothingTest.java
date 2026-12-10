package de.keksuccino.fancymenu.customization.element.elements.progressbar;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Covers the smooth filling animation of progress bars, which has to fill the bar at the same speed at every frame rate.
 */
class ProgressBarSmoothingTest {

    private static final float EPSILON = 1.0E-4F;
    private static final int[] FRAME_RATES = {20, 30, 60, 144, 240, 1000};

    @Test
    void barFillsAtTheSameSpeedAtEveryFrameRate() {
        float after60Fps = progressAfter(0.5F, 60);
        for (int fps : FRAME_RATES) {
            assertEquals(after60Fps, progressAfter(0.5F, fps), EPSILON, "Progress after half a second at " + fps + " FPS");
        }
    }

    @Test
    void barReachesTheTargetAfterTheSameTimeAtEveryFrameRate() {
        float secondsAt60Fps = secondsUntilFull(60);
        for (int fps : FRAME_RATES) {
            // One frame of the lowest tested frame rate is the precision the counted frames allow
            assertEquals(secondsAt60Fps, secondsUntilFull(fps), 1.0F / FRAME_RATES[0], "Seconds until full at " + fps + " FPS");
        }
    }

    @Test
    void barMovesFivePercentOfTheGapPerFrameAt60Fps() {
        assertEquals(0.05F, ProgressBarElement.smoothProgress(0.0F, 1.0F, 1.0F / 60.0F), EPSILON);
        assertEquals(0.95F, ProgressBarElement.smoothProgress(1.0F, 0.0F, 1.0F / 60.0F), EPSILON);
        assertEquals(0.525F, ProgressBarElement.smoothProgress(0.5F, 1.0F, 1.0F / 60.0F), EPSILON);
    }

    @Test
    void barDoesNotMoveWithoutElapsedTime() {
        assertEquals(0.3F, ProgressBarElement.smoothProgress(0.3F, 0.8F, 0.0F));
        assertEquals(0.3F, ProgressBarElement.smoothProgress(0.3F, 0.8F, -1.0F));
    }

    @Test
    void longPausesDoNotMakeTheBarJumpToTheTarget() {
        float afterLongPause = ProgressBarElement.smoothProgress(0.0F, 1.0F, 30.0F);
        assertEquals(ProgressBarElement.smoothProgress(0.0F, 1.0F, 1.0F), afterLongPause);
        assertTrue(afterLongPause > 0.0F);
        assertTrue(afterLongPause < 1.0F);
    }

    @Test
    void barSnapsToTheTargetOnceTheGapIsNegligible() {
        assertEquals(0.5F, ProgressBarElement.smoothProgress(0.4995F, 0.5F, 1.0F / 60.0F));
        assertEquals(0.5F, ProgressBarElement.smoothProgress(0.5005F, 0.5F, 1.0F / 60.0F));
    }

    private static float progressAfter(float seconds, int fps) {
        float progress = 0.0F;
        int frames = Math.round(seconds * fps);
        for (int i = 0; i < frames; i++) {
            progress = ProgressBarElement.smoothProgress(progress, 1.0F, 1.0F / fps);
        }
        return progress;
    }

    private static float secondsUntilFull(int fps) {
        float progress = 0.0F;
        int frames = 0;
        while (progress < 1.0F) {
            progress = ProgressBarElement.smoothProgress(progress, 1.0F, 1.0F / fps);
            frames++;
            assertTrue(frames < fps * 60, "The bar did not fill within a minute at " + fps + " FPS");
        }
        return (float) frames / fps;
    }

}
