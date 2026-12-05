package de.keksuccino.fancymenu.util.resource.resources.texture.afma;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the playback of AFMA textures: play cycles, pausing, the frame a reset restores, and the frames the stream thread decodes ahead of playback,
 * through the real playback and stream thread iterations without files.
 */
class AfmaTextureTest {

    /** The fake clock steps like a game rendering at 100 FPS. **/
    private static final long STEP_MS = 10L;

    private long now = 1_000_000L;
    private final List<AfmaTexture> textures = new ArrayList<>();

    @AfterEach
    void closeTextures() {
        for (AfmaTexture texture : this.textures) texture.close();
    }

    @Test
    void loopingTextureCountsEveryFinishedCycleUntilItsLastOne() {
        AfmaTexture infinite = new AfmaTexture();
        infinite.numPlays.set(0);
        AfmaTexture finite = new AfmaTexture();
        finite.numPlays.set(1);

        assertTrue(infinite.handleCycleBoundary());
        assertTrue(infinite.handleCycleBoundary());
        assertFalse(finite.handleCycleBoundary());

        assertEquals(2, infinite.getCompletedPlayCycles());
        assertTrue(infinite.pendingStartEvent);
        assertEquals(1, finite.getCompletedPlayCycles());
    }

    @Test
    void heldSingleMainFrameAfterIntroCompletesOneCycleAfterItsDelay() {
        AfmaTexture texture = new AfmaTexture();
        texture.decoded.set(true);
        texture.numPlays.set(0);
        texture.introFrameCount = 3;
        texture.frameCount = 1;
        texture.playbackInitialized = true;
        texture.playbackIntro = false;
        texture.playbackIndex = 0;
        texture.playbackFrameDelayMs = 100L;
        assertTrue(texture.shouldIdleOnTerminalSingleMainFrame());

        // The frame just got shown, so its delay is not over yet
        texture.playbackFrameStartMs = System.currentTimeMillis() + 60_000L;
        texture.advancePlaybackIfNeeded();
        assertEquals(0, texture.getCompletedPlayCycles());

        texture.playbackFrameStartMs = 0L;
        texture.advancePlaybackIfNeeded();
        assertEquals(1, texture.getCompletedPlayCycles());

        texture.advancePlaybackIfNeeded();
        assertEquals(1, texture.getCompletedPlayCycles());
        assertTrue(texture.isPlaying());
    }

    /**
     * The first frame after a reset already shows through the restored reset frame snapshot, so it doesn't get applied onto the composed snapshot again.
     * That is intro frame zero of textures with intro, and main frame zero of textures without.
     */
    @Test
    void restoredResetFrameIsTheFirstFrameOfTheTexture() {
        AfmaTexture withIntro = resetFrameTexture(true, 2);
        AfmaTexture withoutIntro = resetFrameTexture(true, 0);

        assertTrue(withIntro.isRestoredResetFrame(preparedFrame(true, 0)));
        assertFalse(withIntro.isRestoredResetFrame(preparedFrame(true, 1)));
        assertFalse(withIntro.isRestoredResetFrame(preparedFrame(false, 0)));
        assertTrue(withoutIntro.isRestoredResetFrame(preparedFrame(false, 0)));
        assertFalse(withoutIntro.isRestoredResetFrame(preparedFrame(false, 1)));
        // Frames get applied normally when no snapshot got restored
        assertFalse(resetFrameTexture(false, 2).isRestoredResetFrame(preparedFrame(true, 0)));
        assertFalse(resetFrameTexture(false, 0).isRestoredResetFrame(preparedFrame(false, 0)));
    }

    @Test
    void pauseWhileRenderedHoldsTheFrameForItsRemainingTime() {
        HeadlessAfmaTexture texture = this.headlessTexture();
        // The first frame shows for 100 ms, it got paused after 50 ms of them and stays paused for 500 ms
        this.renderFor(texture, 50L);
        texture.pause();
        this.renderFor(texture, 500L);
        assertEquals(0, texture.appliedFrames);
        texture.play();

        this.renderFor(texture, 40L);
        assertEquals(0, texture.appliedFrames);
        this.renderFor(texture, 20L);
        assertEquals(1, texture.appliedFrames);
    }

    @Test
    void pausesOfOtherUsersWithoutRenderingDontStallATexture() {
        HeadlessAfmaTexture texture = this.headlessTexture();
        // Every frame, one user shows the texture and another one pauses it afterwards, like widgets pause the backgrounds of their hidden states.
        // The stream thread mostly runs while the texture is paused then.
        for (long elapsed = 0L; elapsed <= 1000L; elapsed += STEP_MS) {
            texture.streamIteration(texture.streamGeneration.get(), this.now);
            texture.play();
            texture.getResourceLocation();
            texture.pause();
            this.now += STEP_MS;
        }

        // Frames of 100 ms in 1 second, ten frames after the first one
        assertEquals(10, texture.appliedFrames);
        assertEquals(2, texture.getCompletedPlayCycles());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2})
    void retainsEveryPendingFrameAcrossRepeatedInactivity(int pendingFrames) {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        iterate(texture, 1000L);
        if (pendingFrames == 1) {
            AfmaTexture.PreparedFrame displayed = texture.pollPrefetchedFrame();
            assertNotNull(displayed);
            texture.playbackIndex = displayed.index;
            displayed.close();
        }
        List<AfmaTexture.PreparedFrame> pending = List.copyOf(texture.prefetchedFrames);
        int nextDecodeIndex = texture.decodeIndex;

        iterate(texture, 11001L);
        iterate(texture, 60000L);

        assertEquals(pending, List.copyOf(texture.prefetchedFrames));
        assertEquals(nextDecodeIndex, texture.decodeIndex);
        assertEquals(2, texture.preparedFrameCount);
        for (AfmaTexture.PreparedFrame frame : pending) {
            assertNotNull(frame.primaryPayload);
            assertNotNull(frame.patchPayload);
        }
    }

    @Test
    void resumesWithEveryDependentFrameInOrder() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        iterate(texture, 1000L);
        iterate(texture, 11001L);
        texture.lastResourceLocationCall = 12000L;

        for (int expectedIndex = 21; expectedIndex <= 25; expectedIndex++) {
            iterate(texture, 12000L);
            AfmaTexture.PreparedFrame next = texture.pollPrefetchedFrame();
            assertNotNull(next);
            assertEquals(expectedIndex, next.index);
            assertFalse(next.intro);
            assertNotNull(next.primaryPayload);
            next.close();
        }
    }

    @Test
    void inactiveEmptyQueueWaitsForRenderingBeforeDecodingMoreFrames() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        iterate(texture, 11001L);
        iterate(texture, 60000L);

        assertTrue(texture.prefetchedFrames.isEmpty());
        assertEquals(21, texture.decodeIndex);
        assertEquals(0, texture.preparedFrameCount);

        texture.lastResourceLocationCall = 60000L;
        iterate(texture, 60000L);

        assertEquals(2, texture.prefetchedFrames.size());
        assertEquals(21, texture.prefetchedFrames.getFirst().index);
    }

    @ParameterizedTest
    @ValueSource(longs = {10999L, 11000L})
    void continuesPrefetchingUntilInactivityTimeoutIsExceeded(long now) {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        iterate(texture, now);

        assertEquals(2, texture.prefetchedFrames.size());
        assertEquals(23, texture.decodeIndex);
    }

    @Test
    void preloadsFramesBeforeTheTextureHasEverBeenRendered() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        texture.lastResourceLocationCall = -1L;

        iterate(texture, 60000L);

        assertEquals(2, texture.prefetchedFrames.size());
        assertEquals(2, texture.preparedFrameCount);
    }

    @Test
    void retainsFramesAcrossIntroToMainTransition() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        texture.introFrameCount = 2;
        texture.playbackIntro = true;
        texture.playbackIndex = 0;
        texture.decodeIntro = true;
        texture.decodeIndex = 1;

        iterate(texture, 1000L);
        iterate(texture, 11001L);

        List<AfmaTexture.PreparedFrame> pending = List.copyOf(texture.prefetchedFrames);
        assertEquals(2, pending.size());
        assertTrue(pending.get(0).intro);
        assertEquals(1, pending.get(0).index);
        assertFalse(pending.get(1).intro);
        assertEquals(0, pending.get(1).index);
        assertFalse(texture.decodeIntro);
        assertEquals(1, texture.decodeIndex);
    }

    @Test
    void retainsLastFrameAndNextLoopsFirstFrame() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        texture.frameCount = 4;
        texture.playbackIndex = 2;
        texture.decodeIndex = 3;

        iterate(texture, 1000L);
        iterate(texture, 11001L);

        List<AfmaTexture.PreparedFrame> pending = List.copyOf(texture.prefetchedFrames);
        assertEquals(2, pending.size());
        assertEquals(3, pending.get(0).index);
        assertEquals(0, pending.get(1).index);
        assertEquals(1, texture.decodeIndex);
        assertEquals(0, texture.cycles.get());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void resetReleasesRetainedFramesAndRestartsTheCorrectSequence(boolean hasIntro) {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        texture.introFrameCount = hasIntro ? 2 : 0;
        iterate(texture, 1000L);
        List<AfmaTexture.PreparedFrame> pending = List.copyOf(texture.prefetchedFrames);
        iterate(texture, 11001L);
        int staleGeneration = texture.streamGeneration.get();

        texture.requestPlaybackReset();

        assertReleased(texture, pending);
        assertEquals(0, texture.decodeIndex);
        assertEquals(hasIntro, texture.decodeIntro);
        assertFalse(texture.playbackInitialized);
        texture.lastResourceLocationCall = 12000L;
        texture.streamIteration(staleGeneration, 12000L);
        assertTrue(texture.prefetchedFrames.isEmpty());
        iterate(texture, 12000L);
        assertEquals(0, texture.prefetchedFrames.getFirst().index);
        assertEquals(hasIntro, texture.prefetchedFrames.getFirst().intro);
    }

    @Test
    void closeAndStreamingFailureReleaseRetainedFrames() {
        InMemoryAfmaTexture closed = this.inMemoryTexture();
        iterate(closed, 1000L);
        List<AfmaTexture.PreparedFrame> closedPending = List.copyOf(closed.prefetchedFrames);
        iterate(closed, 11001L);
        InMemoryAfmaTexture failed = this.inMemoryTexture();
        iterate(failed, 1000L);
        List<AfmaTexture.PreparedFrame> failedPending = List.copyOf(failed.prefetchedFrames);
        iterate(failed, 11001L);

        closed.close();
        failed.failStreaming("Expected test failure", null);

        assertReleased(closed, closedPending);
        assertTrue(closed.isClosed());
        // A closed texture decodes nothing anymore
        closed.lastResourceLocationCall = 12000L;
        iterate(closed, 12000L);
        assertEquals(2, closed.preparedFrameCount);
        assertReleased(failed, failedPending);
        assertTrue(failed.isLoadingFailed());
        assertFalse(failed.isPlaying());
    }

    @Test
    void terminalSingleMainFrameStillReleasesUnneededPrefetch() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        texture.frameCount = 1;
        texture.introFrameCount = 2;
        texture.playbackIntro = true;
        texture.playbackIndex = 1;
        texture.decodeIndex = 0;
        iterate(texture, 1000L);
        List<AfmaTexture.PreparedFrame> pending = List.copyOf(texture.prefetchedFrames);
        texture.playbackIntro = false;
        texture.playbackIndex = 0;

        iterate(texture, 11001L);

        assertReleased(texture, pending);
        assertEquals(2, texture.preparedFrameCount);
    }

    @Test
    void pauseRetainsPendingFramesWithoutDecodingMore() {
        InMemoryAfmaTexture texture = this.inMemoryTexture();
        iterate(texture, 1000L);
        AfmaTexture.PreparedFrame first = texture.prefetchedFrames.getFirst();
        texture.pause();

        iterate(texture, 11001L);

        assertSame(first, texture.prefetchedFrames.getFirst());
        assertNotNull(first.primaryPayload);
        assertEquals(2, texture.preparedFrameCount);
    }

    @NotNull
    private InMemoryAfmaTexture inMemoryTexture() {
        InMemoryAfmaTexture texture = new InMemoryAfmaTexture();
        this.textures.add(texture);
        return texture;
    }

    @NotNull
    private HeadlessAfmaTexture headlessTexture() {
        HeadlessAfmaTexture texture = new HeadlessAfmaTexture();
        this.textures.add(texture);
        return texture;
    }

    private void renderFor(@NotNull AfmaTexture texture, long durationMs) {
        for (long elapsed = 0L; elapsed < durationMs; elapsed += STEP_MS) {
            texture.streamIteration(texture.streamGeneration.get(), this.now);
            texture.getResourceLocation();
            this.now += STEP_MS;
        }
    }

    private static void iterate(@NotNull AfmaTexture texture, long now) {
        texture.streamIteration(texture.streamGeneration.get(), now);
    }

    private static void assertReleased(@NotNull AfmaTexture texture, @NotNull List<AfmaTexture.PreparedFrame> frames) {
        assertFalse(frames.isEmpty());
        assertTrue(texture.prefetchedFrames.isEmpty());
        for (AfmaTexture.PreparedFrame frame : frames) {
            assertNull(frame.primaryPayload);
            assertNull(frame.patchPayload);
        }
    }

    @NotNull
    private static AfmaTexture resetFrameTexture(boolean restored, int introFrameCount) {
        AfmaTexture texture = new AfmaTexture();
        texture.playbackResetFrameRestored = restored;
        texture.introFrameCount = introFrameCount;
        return texture;
    }

    @NotNull
    private static AfmaTexture.PreparedFrame preparedFrame(boolean intro, int index) {
        return new AfmaTexture.PreparedFrame(intro, index, 100L, AfmaFrameDescriptor.full("frames/" + index + ".bin"), null, null);
    }

    /**
     * A texture in the middle of its main frames, whose frames get decoded from small payloads in memory. Only payload I/O is replaced:
     * queueing, cursor advancement, inactivity, and cleanup use production code.
     */
    private static final class InMemoryAfmaTexture extends AfmaTexture {

        private int preparedFrameCount;

        private InMemoryAfmaTexture() {
            this.frameCount = 114;
            this.playbackInitialized = true;
            this.playbackIndex = 20;
            this.decodeIndex = 21;
            this.lastResourceLocationCall = 1000L;
        }

        @Override
        protected PreparedFrame prepareNextFrame(int generation) {
            boolean intro = this.decodeIntro;
            int index = this.decodeIndex;
            if (!this.advanceDecodeCursor(generation)) return null;
            this.preparedFrameCount++;
            return new PreparedFrame(intro, index, 41L, AfmaFrameDescriptor.full("frame"), new RawPayload(new byte[]{1}), new RawPayload(new byte[]{2}));
        }

    }

    /**
     * Four frames of 100 ms that loop forever, which got the first frame on the canvas when the test started. Frames have no payloads, the canvas only counts the frames
     * that get applied to it, playback runs on the fake clock and the test runs the iterations of the stream thread itself.
     */
    private final class HeadlessAfmaTexture extends AfmaTexture {

        private int appliedFrames;

        private HeadlessAfmaTexture() {
            this.decoded.set(true);
            this.frameCount = 4;
            this.frameDelaysMs = new long[]{100L, 100L, 100L, 100L};
            this.playbackInitialized = true;
            this.playbackIndex = 0;
            this.playbackFrameStartMs = AfmaTextureTest.this.now;
            this.playbackFrameDelayMs = 100L;
            this.decodeIndex = 1;
        }

        @Override
        protected long currentTimeMillis() {
            return AfmaTextureTest.this.now;
        }

        @Override
        protected void startTickerIfNeeded() {
        }

        @Override
        @Nullable
        protected PreparedFrame prepareNextFrame(int generation) {
            boolean intro = this.decodeIntro;
            int index = this.decodeIndex;
            long delay = this.resolveFrameDelay(intro, index);
            if (!this.advanceDecodeCursor(generation)) return null;
            return new PreparedFrame(intro, index, delay, AfmaFrameDescriptor.full("frame"), null, null);
        }

        @Override
        protected void applyPreparedFrame(@NotNull PreparedFrame preparedFrame) {
            this.appliedFrames++;
        }

    }

}
