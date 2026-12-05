package de.keksuccino.fancymenu.util.resource.resources.texture.fma;

import com.mojang.blaze3d.platform.NativeImage;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Covers the playback of FMA textures: play cycles, pausing, and streams of older generations, which a reset replaced while they still run
 * and which must change nothing of the playback of the reset.
 */
class FmaTextureTest {

    /** The fake clock steps like a game rendering at 100 FPS. **/
    private static final long STEP_MS = 10L;
    /** Most stream thread iterations that can run without waiting, which are a few per shown frame. **/
    private static final int MAX_ITERATIONS_WITHOUT_WAITING = 8;

    private long now = 1_000_000L;

    @Test
    void loopingTextureCountsEveryFinishedCycleUntilItsLastOne() {
        FmaTexture infinite = new FmaTexture();
        infinite.numPlays.set(0);
        FmaTexture finite = new FmaTexture();
        finite.numPlays.set(1);

        assertEquals(FmaTexture.CycleBoundaryResult.RESTART, infinite.handleCycleBoundary(infinite.streamGeneration.get()));
        assertEquals(FmaTexture.CycleBoundaryResult.RESTART, infinite.handleCycleBoundary(infinite.streamGeneration.get()));
        assertEquals(FmaTexture.CycleBoundaryResult.STOP, finite.handleCycleBoundary(finite.streamGeneration.get()));

        assertEquals(2, infinite.getCompletedPlayCycles());
        assertTrue(infinite.pendingStartEvent);
        assertEquals(1, finite.getCompletedPlayCycles());
        assertFalse(finite.isPlaying());
    }

    @Test
    void heldSingleMainFrameCompletesOneCycleAfterItsDelay() {
        FmaTexture texture = new FmaTexture();
        texture.numPlays.set(0);
        texture.frameCount = 1;
        texture.playbackInitialized = true;
        texture.playbackIntro = false;
        texture.playbackIndex = 0;
        texture.playbackFrameStartMs = 1000L;
        texture.playbackFrameDelayMs = 200L;
        assertTrue(texture.shouldIdleOnSingleInfiniteMainFrame());

        texture.completeHeldMainFrameCycle(1199L);
        assertEquals(0, texture.getCompletedPlayCycles());

        texture.completeHeldMainFrameCycle(1200L);
        assertEquals(1, texture.getCompletedPlayCycles());

        texture.completeHeldMainFrameCycle(60_000L);
        assertEquals(1, texture.getCompletedPlayCycles());
        assertTrue(texture.isPlaying());
    }

    @Test
    void pauseWhileRenderedHoldsTheFrameForItsRemainingTime() {
        HeadlessFmaTexture texture = new HeadlessFmaTexture();
        try {
            // The first frame shows for 100 ms, it got paused after 50 ms of them and stays paused for 500 ms
            this.renderFor(texture, 50L);
            assertEquals(1, texture.uploads);
            texture.pause();
            this.renderFor(texture, 500L);
            assertEquals(1, texture.uploads);
            texture.play();

            this.renderFor(texture, 40L);
            assertEquals(1, texture.uploads);
            this.renderFor(texture, 20L);
            assertEquals(2, texture.uploads);
        } finally {
            texture.close();
        }
    }

    @Test
    void pausesOfOtherUsersWithoutRenderingDontStallATexture() {
        HeadlessFmaTexture texture = new HeadlessFmaTexture();
        try {
            // Every frame, one user shows the texture and another one pauses it afterwards, like widgets pause the backgrounds of their hidden states.
            // The stream thread mostly runs while the texture is paused then.
            for (long elapsed = 0L; elapsed <= 1000L; elapsed += STEP_MS) {
                runStream(texture, this.now);
                texture.play();
                texture.getResourceLocation();
                texture.pause();
                this.now += STEP_MS;
            }

            // Frames of 100 ms in 1 second, the first frame and ten frames after it
            assertEquals(11, texture.uploads);
            assertEquals(2, texture.getCompletedPlayCycles());
        } finally {
            texture.close();
        }
    }

    @Test
    void currentGenerationPublishesItsFrameAndPlaybackStateTogether() {
        FmaTexture texture = new FmaTexture();
        try {
            int generation = texture.streamGeneration.get();
            FmaTexture.DecodedFrame frame = new FmaTexture.DecodedFrame(false, 3, 25L, new NativeImage(1, 1, true));

            assertTrue(texture.publishDecodedFrame(frame, generation, 123L));
            assertSame(frame, texture.pendingUploadFrame.get());
            assertTrue(texture.playbackInitialized);
            assertFalse(texture.playbackIntro);
            assertEquals(3, texture.playbackIndex);
            assertEquals(123L, texture.playbackFrameStartMs);
            assertEquals(25L, texture.playbackFrameDelayMs);
        } finally {
            texture.close();
        }
    }

    @Test
    void staleGenerationDoesntPublishItsFrame() {
        FmaTexture texture = new FmaTexture();
        try {
            int staleGeneration = texture.streamGeneration.get();
            texture.requestPlaybackReset();

            FmaTexture.DecodedFrame staleFrame = new FmaTexture.DecodedFrame(false, 0, 10L, new NativeImage(1, 1, true));
            assertFalse(texture.publishDecodedFrame(staleFrame, staleGeneration, 123L));
            assertNull(staleFrame.nativeImage);
            assertNull(texture.pendingUploadFrame.get());
            assertFalse(texture.playbackInitialized);
        } finally {
            texture.close();
        }
    }

    @Test
    void staleGenerationDoesntTakeTheStartEventOrCountACycleOfTheReset() {
        FmaTexture texture = new FmaTexture();
        texture.streamGeneration.set(2);
        texture.pendingStartEvent = true;
        texture.numPlays.set(1);
        texture.cycles.set(0);
        texture.playRequested = true;
        texture.maxLoopsReached = false;

        texture.maybeEmitStartEvent(false, 0, 1);
        FmaTexture.CycleBoundaryResult result = texture.handleCycleBoundary(1);

        assertTrue(texture.pendingStartEvent);
        assertEquals(FmaTexture.CycleBoundaryResult.STALE, result);
        assertEquals(0, texture.cycles.get());
        assertTrue(texture.playRequested);
        assertFalse(texture.maxLoopsReached);
    }

    @Test
    void streamThatStopsAtItsLastCycleRightBeforeAResetDoesntStopThePlaybackOfTheReset() {
        StaleStopTexture texture = new StaleStopTexture();
        texture.numPlays.set(1);

        texture.reset();

        assertTrue(texture.stoppedBeforeReset);
        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());
    }

    @Test
    void onlyTheCurrentGenerationTakesItsFrames() {
        FmaTexture texture = new FmaTexture();
        texture.streamGeneration.set(2);
        FmaTexture.DecodedFrame frame = new FmaTexture.DecodedFrame(false, 0, 10L, new NativeImage(1, 1, true));
        texture.prefetchedFrames.add(frame);

        try {
            assertNull(texture.pollPrefetchedFrame(1));
            assertSame(frame, texture.prefetchedFrames.peekFirst());
            assertSame(frame, texture.pollPrefetchedFrame(2));
            assertTrue(texture.prefetchedFrames.isEmpty());
        } finally {
            frame.close();
            texture.clearPrefetchedFramesLocked();
        }
    }

    private void renderFor(@NotNull HeadlessFmaTexture texture, long durationMs) {
        for (long elapsed = 0L; elapsed < durationMs; elapsed += STEP_MS) {
            runStream(texture, this.now);
            texture.getResourceLocation();
            this.now += STEP_MS;
        }
    }

    /**
     * Runs stream thread iterations until the stream thread waits, like it does between two frames of the game.
     */
    private static void runStream(@NotNull FmaTexture texture, long now) {
        for (int i = 0; i < MAX_ITERATIONS_WITHOUT_WAITING; i++) {
            if (texture.streamIteration(texture.streamGeneration.get(), now) > 0L) return;
        }
        fail("The stream thread never waited");
    }

    /**
     * Four frames of 100 ms that loop forever, which decode to tiny images and only get counted instead of uploaded to a texture.
     * Playback runs on the fake clock and the test runs the iterations of the stream thread itself.
     */
    private final class HeadlessFmaTexture extends FmaTexture {

        private int uploads;

        private HeadlessFmaTexture() {
            this.decoded.set(true);
            this.frameCount = 4;
            this.frameDelaysMs = new long[]{100L, 100L, 100L, 100L};
        }

        @Override
        protected long currentTimeMillis() {
            return FmaTextureTest.this.now;
        }

        @Override
        protected void startTickerIfNeeded() {
        }

        @Override
        @NotNull
        protected NativeImage decodeFrameImage(boolean intro, int index) {
            return new NativeImage(1, 1, true);
        }

        @Override
        protected void uploadPendingFrameToTexture() {
            DecodedFrame frame = this.pendingUploadFrame.getAndSet(null);
            if (frame == null) return;
            this.uploads++;
            frame.close();
        }

    }

    /**
     * A texture whose stream finishes its last play cycle right before a reset takes the stream state lock, which is the latest moment it still can.
     */
    private static final class StaleStopTexture extends FmaTexture {

        private boolean stoppedBeforeReset;

        @Override
        protected void requestPlaybackReset() {
            this.stoppedBeforeReset = this.handleCycleBoundary(this.streamGeneration.get()) == CycleBoundaryResult.STOP;
            super.requestPlaybackReset();
        }

        @Override
        protected void startTickerIfNeeded() {
        }

    }

}
