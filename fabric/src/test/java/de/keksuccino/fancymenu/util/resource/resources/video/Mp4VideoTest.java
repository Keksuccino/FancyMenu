package de.keksuccino.fancymenu.util.resource.resources.video;

import de.keksuccino.fancymenu.util.threading.MainThreadTaskExecutor;
import de.keksuccino.fancymenu.util.watermedia.WatermediaDeferredPlayerReleaseTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Mp4VideoTest {

    @AfterEach
    void dropTheDeferredReleaseTasksOfClosedVideos() {
        // Closing a video queues its deferred release for the next client ticks, which never come in unit tests
        MainThreadTaskExecutor.getAndClearQueue(MainThreadTaskExecutor.ExecuteTiming.PRE_CLIENT_TICK);
    }

    @Test
    void activePlayerIsReleasedBeforeSoundEngineReloadWithPlaybackPositionPreserved() {
        TestMp4Video video = new TestMp4Video();
        TestPlayer player = new TestPlayer(1432L);
        video.mediaPlayer = player;
        video.playRequested = true;
        video.seekRequestedMs = -1L;
        video.stopRequestVersion = 7L;
        video.framePresented = true;

        video.releasePlayerBeforeSoundEngineReload();

        assertNull(video.mediaPlayer);
        assertEquals(1432L, video.seekRequestedMs);
        assertEquals(8L, video.stopRequestVersion);
        assertFalse(video.framePresented);
        assertTrue(player.paused);
        assertEquals(1, player.releaseCount);
    }

    @Test
    void explicitPendingSeekTakesPrecedenceOverReportedPositionOnSoundEngineReload() {
        TestMp4Video video = new TestMp4Video();
        TestPlayer player = new TestPlayer(1432L);
        video.mediaPlayer = player;
        video.playRequested = true;
        video.seekRequestedMs = 275L;

        video.releasePlayerBeforeSoundEngineReload();

        assertEquals(275L, video.seekRequestedMs);
        assertEquals(1, player.releaseCount);
    }

    @Test
    void retryAfterSoundEngineReloadPreservesPausedPlaybackIntent() {
        TestMp4Video video = new TestMp4Video();
        video.playRequested = true;
        video.pausedRequested = true;

        video.retryPlayerAfterSoundEngineReload();

        assertEquals(1, video.queuedInitializationCount);
        assertTrue(video.pausedRequested);
    }

    @Test
    void stoppedClosedAndAlreadyAttachedPlayersAreNotRetriedAfterSoundEngineReload() {
        TestMp4Video stoppedVideo = new TestMp4Video();
        stoppedVideo.retryPlayerAfterSoundEngineReload();

        TestMp4Video closedVideo = new TestMp4Video();
        closedVideo.playRequested = true;
        closedVideo.closed = true;
        closedVideo.retryPlayerAfterSoundEngineReload();

        TestMp4Video attachedVideo = new TestMp4Video();
        attachedVideo.playRequested = true;
        attachedVideo.mediaPlayer = new TestPlayer(0L);
        attachedVideo.retryPlayerAfterSoundEngineReload();

        assertEquals(0, stoppedVideo.queuedInitializationCount);
        assertEquals(0, closedVideo.queuedInitializationCount);
        assertEquals(0, attachedVideo.queuedInitializationCount);
    }

    @Test
    void soundEngineReloadReleasesPlayerOfClosedVideoBeforeItsDeferredReleaseAndOnlyOnce() {
        TestMp4Video video = new TestMp4Video();
        TestPlayer player = new TestPlayer(0L);
        video.mediaPlayer = player;

        video.close();
        assertEquals(0, player.releaseCount);
        // Like a sound engine reload that happens before the deferred release of the close got its turn
        video.releasePlayerBeforeSoundEngineReload();
        assertEquals(1, player.releaseCount);

        // Neither the deferred release of the close (the first release token of the video), the client shutdown nor another reload may release the player a second time
        video.runDeferredPlayerRelease(player, 1L, 0);
        WatermediaDeferredPlayerReleaseTracker.release(player);
        video.releasePlayerBeforeSoundEngineReload();
        assertEquals(1, player.releaseCount);
    }

    @Test
    void soundEngineReloadNeverReleasesPlayerThatTheDeferredReleaseTrackerReleasedAlready() {
        TestMp4Video video = new TestMp4Video();
        TestPlayer player = new TestPlayer(0L);
        video.mediaPlayer = player;

        video.close();
        WatermediaDeferredPlayerReleaseTracker.release(player);
        video.releasePlayerBeforeSoundEngineReload();

        assertEquals(1, player.releaseCount);
    }

    @Test
    void lastFrameStaysVisibleWhileBufferingOnlyAfterAFrameWasPresented() {
        TestMp4Video video = new TestMp4Video();
        video.playRequested = true;

        assertFalse(video.shouldPresentFrame("BUFFERING"));
        assertTrue(video.shouldPresentFrame("PLAYING"));

        video.framePresented = true;
        assertTrue(video.shouldPresentFrame("BUFFERING"));
        assertFalse(video.shouldPresentFrame("ENDED"));

        video.playRequested = false;
        assertFalse(video.shouldPresentFrame("PLAYING"));
    }

    private static final class TestMp4Video extends Mp4Video {

        private int queuedInitializationCount;

        @Override
        protected void queuePlayerInitializationTask() {
            this.queuedInitializationCount++;
        }

    }

    /** Stands in for a WaterMedia player, which the reflection bridge controls through its public methods. */
    public static final class TestPlayer {

        private final long time;
        private boolean paused;
        private int releaseCount;

        private TestPlayer(long time) {
            this.time = time;
        }

        public long time() {
            return this.time;
        }

        public boolean pause(boolean paused) {
            this.paused = paused;
            return true;
        }

        public void stop() {
        }

        public void release() {
            this.releaseCount++;
        }

    }

}
