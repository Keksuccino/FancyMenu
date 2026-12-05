package de.keksuccino.fancymenu.util.resource.resources.texture.animated;

import de.keksuccino.fancymenu.util.resource.resources.texture.LogCapture;
import de.keksuccino.fancymenu.util.resource.resources.texture.ReadGate;
import de.keksuccino.fancymenu.util.resource.resources.texture.apng.ApngImage;
import de.keksuccino.fancymenu.util.resource.resources.texture.apng.ApngTestFiles;
import de.keksuccino.fancymenu.util.resource.resources.texture.gif.GifTestFiles;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Loads and plays images of every animated format through their real textures, on a fake clock that steps like a game rendering at 100 FPS,
 * and checks play cycles, pausing, restarting, and what happens to the sources of the images.
 */
class AnimatedImageTextureTest {

    private static final long STEP_NANOS = 10_000_000L;

    private long now = 1_000_000_000L;
    private final AnimatedImageTestSupport.ManualExecutor executor = new AnimatedImageTestSupport.ManualExecutor(() -> this.now);
    private final List<AnimatedImageTexture> textures = new ArrayList<>();

    @AfterEach
    void closeTextures() {
        for (AnimatedImageTexture texture : this.textures) TestTextures.closeAndCheckMemory(texture, this.executor);
    }

    @Test
    void loopingAnimationCountsEveryFinishedCycleUntilItsLastOne() {
        AnimatedImageTexture infinite = this.create(TestTextures.Format.APNG);
        infinite.numPlays.set(AnimatedImage.INFINITE_PLAYS);
        AnimatedImageTexture finite = this.create(TestTextures.Format.APNG);
        finite.numPlays.set(2);

        assertTrue(infinite.handleCycleBoundary(1));
        assertTrue(infinite.handleCycleBoundary(1));
        assertTrue(finite.handleCycleBoundary(1));
        assertFalse(finite.handleCycleBoundary(1));

        assertEquals(2, infinite.getCompletedPlayCycles());
        assertTrue(infinite.pendingStartEvent);
        assertTrue(infinite.isPlaying());
        assertEquals(2, finite.getCompletedPlayCycles());
    }

    @Test
    void stoppingFinishedAnimationMakesItPlayableAgain() {
        AnimatedImageTexture texture = this.create(TestTextures.Format.APNG);
        texture.numPlays.set(1);
        assertFalse(texture.handleCycleBoundary(1));
        assertTrue(texture.maxLoopsReached);
        assertFalse(texture.isPlaying());

        texture.stop();

        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());
        assertTrue(texture.restartRequested);
    }

    @Test
    void pausingAndPlayingKeepsTheProgress() {
        AnimatedImageTexture texture = this.create(TestTextures.Format.APNG);
        texture.numPlays.set(AnimatedImage.INFINITE_PLAYS);
        texture.handleCycleBoundary(1);

        texture.pause();
        texture.pause();
        assertTrue(texture.isPaused());
        assertFalse(texture.isPlaying());

        texture.play();
        assertFalse(texture.isPaused());
        assertTrue(texture.isPlaying());
        assertEquals(1, texture.getCompletedPlayCycles());
        assertFalse(texture.restartRequested);
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void stillImageCountsAsPlayedOnceItGetsShown(TestTextures.Format format) {
        AnimatedImageTexture texture = this.load(format, format.stillImage());
        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());

        this.render(texture);

        // Things that wait for a texture to finish playing, like game intros, must not wait forever for still images
        assertFalse(texture.isPlaying());
        assertEquals(1, texture.getCompletedPlayCycles());
        texture.reset();
        assertTrue(texture.isPlaying());
        assertEquals(0, texture.getCompletedPlayCycles());
        this.render(texture);
        assertFalse(texture.isPlaying());
        assertEquals(1, texture.getCompletedPlayCycles());
        assertEquals(1, TestTextures.uploads(texture));
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void pauseWhileRenderedHoldsTheFrameForItsRemainingTime(TestTextures.Format format) {
        AnimatedImageTexture texture = this.load(format, format.fourFrames());
        // The first frame shows for 100 ms, it got paused after 50 ms of them and stays paused for 500 ms
        this.renderFor(texture, 50_000_000L);
        texture.pause();
        this.renderFor(texture, 500_000_000L);
        assertEquals(1, TestTextures.uploads(texture));
        texture.play();

        this.renderFor(texture, 40_000_000L);
        assertEquals(1, TestTextures.uploads(texture));
        this.renderFor(texture, 20_000_000L);
        assertEquals(2, TestTextures.uploads(texture));
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void pausesOfOtherUsersWithoutRenderingDontStallATexture(TestTextures.Format format) {
        AnimatedImageTexture texture = this.load(format, format.fourFrames());
        // Every frame, one user shows the texture and another one pauses it afterwards, like widgets pause the backgrounds of their hidden states
        for (long elapsed = 0L; elapsed <= 1_000_000_000L; elapsed += STEP_NANOS) {
            texture.play();
            this.render(texture);
            texture.pause();
            this.now += STEP_NANOS;
        }

        // Frames of 100 ms in 1 second, the first frame and ten frames after it
        assertEquals(11, TestTextures.uploads(texture));
        assertEquals(2, texture.getCompletedPlayCycles());
    }

    @Test
    void listenerCanRestartTheTextureWhenItsLastPlayFinished() {
        AnimatedImageTexture texture = this.load(TestTextures.Format.APNG, ApngTestFiles.threeFrames(1));
        List<Boolean> finished = new ArrayList<>();
        TestTextures.recorder(texture).onFinishedPlaying = () -> {
            finished.add(texture.isPlaying());
            if (finished.size() == 1) texture.reset();
        };

        // Two plays of three frames of 100 ms each
        this.renderFor(texture, 1_000_000_000L);

        assertEquals(2, finished.size());
        assertFalse(texture.isPlaying());
        assertEquals(6, TestTextures.uploads(texture));
    }

    @Test
    void playsSkippedWhileNobodyRenderedTheTextureCountAsFinished() {
        // Two frames of 20 ms, five plays. The stream decodes a few frames ahead, which get dropped while nobody renders the texture for a while.
        byte[] file = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().animationControl(2, 5)
                .frameControl(4, 4, 0, 0, 1, 50, 0, 0).imageData(ApngTestFiles.solid(4, 4, 255, 0, 0, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 0, 255, 0, 255))
                .end();
        AnimatedImageTexture texture = this.load(TestTextures.Format.APNG, file);
        this.renderFor(texture, 30_000_000L);
        this.now += AnimatedFrameStream.INACTIVITY_TIMEOUT_NANOS + STEP_NANOS;
        this.executor.runTasks();

        this.renderFor(texture, 1_000_000_000L);

        assertEquals(5, texture.getCompletedPlayCycles());
        assertFalse(texture.isPlaying());
    }

    @Test
    void framesThatALaterFrameOfTheSameRenderReplacesDontGetUploaded() throws IOException {
        // Six frames of 20 ms that each cover the whole canvas, rendered every 50 ms, so two or three frames are due per render, of which only the last one needs an upload
        byte[] file = ApngTestFiles.png(4, 4, 8, ApngImage.COLOR_TYPE_RGBA).header().animationControl(6, 0)
                .frameControl(4, 4, 0, 0, 1, 50, 0, 0).imageData(ApngTestFiles.solid(4, 4, 255, 0, 0, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 0, 255, 0, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 0, 0, 255, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 255, 255, 0, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 0, 255, 255, 255))
                .frame(4, 4, 0, 0, 1, 50, 0, 0, ApngTestFiles.solid(4, 4, 255, 0, 255, 255))
                .end();
        int[][] expected = ApngTestFiles.composeAll(file);
        AnimatedImageTexture texture = this.load(TestTextures.Format.APNG, file);
        this.render(texture);

        for (int render = 0; render < 10; render++) {
            this.now += 50_000_000L;
            this.render(texture);
            TestTextures.UploadRecorder recorder = TestTextures.recorder(texture);
            assertArrayEquals(expected[recorder.lastUploadedFrame], recorder.pixels, "render " + render);
        }

        assertEquals(11, TestTextures.uploads(texture));
    }

    @Test
    void gifLoopCountPlaysOneMoreTimeThanItSaysLikeBrowsersAndZeroLoopsForever() {
        // Without loop extension, a GIF plays once
        AnimatedImageTexture once = this.load(TestTextures.Format.GIF, threeGifFrames(-1));
        this.playUntilFinished(once, 200);
        assertEquals(1, once.getCompletedPlayCycles());
        assertFalse(once.isPlaying());
        assertEquals(3, TestTextures.uploads(once));

        AnimatedImageTexture twice = this.load(TestTextures.Format.GIF, threeGifFrames(1));
        this.playUntilFinished(twice, 200);
        assertEquals(2, twice.getCompletedPlayCycles());
        assertFalse(twice.isPlaying());
        assertEquals(6, TestTextures.uploads(twice));

        // A play takes 60 ms, and the last of the 400 renders happens 3990 ms after the first one, which showed the first frame of the first play
        AnimatedImageTexture forever = this.load(TestTextures.Format.GIF, threeGifFrames(0));
        this.playUntilFinished(forever, 400);
        assertEquals(66, forever.getCompletedPlayCycles());
        assertTrue(forever.isPlaying());
    }

    @Test
    void gifFramesWithoutVisiblePixelsOnlyTakeUpTheirTime() {
        // The second frame lies completely outside the canvas, so it shows the canvas of the first frame for its 100 ms without any upload
        GifTestFiles.Gif gif = GifTestFiles.gif(4, 4, TestTextures.GIF_COLORS).netscapeLoop(0);
        gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(4, 4, 0));
        gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 1).at(10, 10));
        gif.graphicControl(1, 10, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 2));
        AnimatedImageTexture texture = this.load(TestTextures.Format.GIF, gif.end());

        // Three plays of 300 ms, then the first frame of the fourth play
        this.playUntilFinished(texture, 91);

        assertEquals(3, texture.getCompletedPlayCycles());
        assertEquals(7, TestTextures.uploads(texture));
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void validImageLoadsThroughTheTexture(TestTextures.Format format) {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(format.fourFrames());

        AnimatedImageTexture texture = this.populate(format, source);

        assertTrue(texture.isReady());
        assertTrue(texture.isLoadingCompleted());
        assertFalse(texture.isLoadingFailed());
        assertEquals(4, texture.getWidth());
        assertEquals(4, texture.getHeight());
        assertTrue(texture.animated);
        assertNotNull(texture.stream.get());
        assertFalse(source.isClosed());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void invalidImageDataPublishesTheFailure(TestTextures.Format format) {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(new byte[] {1, 2, 3});

        AnimatedImageTexture texture = this.populate(format, source);

        assertTrue(texture.loadingFailed.get());
        assertTrue(texture.isReady());
        assertTrue(texture.isLoadingFailed());
        assertFalse(texture.isLoadingCompleted());
        assertNull(texture.getResourceLocation());
        assertTrue(source.isClosed());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void closedTextureNeitherOpensItsSourceNorCopiesItsStream(TestTextures.Format format) {
        AnimatedImageTexture texture = this.create(format);
        texture.closed.set(true);
        AtomicBoolean opened = new AtomicBoolean();
        AtomicBoolean streamClosed = new AtomicBoolean();
        ByteArrayInputStream in = new ByteArrayInputStream(new byte[10]) {
            @Override
            public void close() {
                streamClosed.set(true);
            }
        };

        texture.populate(() -> {
            opened.set(true);
            return new AnimatedImageTestSupport.MemorySource(format.stillImage());
        }, "image");
        texture.populate(in, "image");

        assertFalse(opened.get());
        assertTrue(streamClosed.get());
        assertEquals(10, in.available());
        assertFalse(texture.loadingFailed.get());
        assertFalse(texture.decoded.get());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void staticImageClosesItsSourceOnceItsTextureShowsIt(TestTextures.Format format) {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(format.stillImage());
        AnimatedImageTexture texture = this.populate(format, source);
        this.executor.runTasks();
        assertFalse(source.isClosed());

        Object location = texture.getResourceLocation();

        assertNotNull(location);
        assertEquals(1, TestTextures.uploads(texture));
        assertTrue(source.isClosed());
        assertNull(texture.stream.get());
        assertSame(location, texture.getResourceLocation());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void animationKeepsShowingItsFrameWhenItsSourceChangesWhileItPlays(TestTextures.Format format) throws Exception {
        byte[] file = format.fourFrames();
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(file);
        AnimatedImageTexture texture = this.populate(format, source);
        this.executor.runTasks();
        Object location = texture.getResourceLocation();
        assertNotNull(location);

        // Frames of 100 ms make the stream decode only two frames ahead, so the third frame gets decoded after the change
        source.data = format.changeFrameData(file, 2);
        this.executor.runTasks();

        assertSame(location, texture.getResourceLocation());
        assertFalse(texture.isLoadingFailed());
        assertTrue(texture.isLoadingCompleted());
        // The animation can't play any further, so things waiting for it to finish don't wait forever
        assertFalse(texture.isPlaying());
        assertTrue(source.isClosed());
        assertNull(texture.stream.get());
        assertSame(location, texture.getResourceLocation());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void animationWhoseSourceChangesBeforeItsFirstFrameFailsToLoad(TestTextures.Format format) throws Exception {
        byte[] file = format.fourFrames();
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(file);
        AnimatedImageTexture texture = this.populate(format, source);
        source.data = format.changeFrameData(file, 0);
        this.executor.runTasks();

        assertNull(texture.getResourceLocation());
        assertTrue(texture.isLoadingFailed());
        assertEquals(0, TestTextures.uploads(texture));
        assertTrue(source.isClosed());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void closingTheTextureClosesTheSourceOfItsStreamWhileATaskIsPending(TestTextures.Format format) {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(format.fourFrames());
        AnimatedImageTexture texture = this.populate(format, source);
        AnimatedFrameStream stream = texture.stream.get();
        assertNotNull(stream);

        texture.close();

        // The pending task still owns the decoder, but the file of the image is closed already
        assertTrue(source.isClosed());
        this.executor.runTasks();
        assertEquals(0L, stream.getNativeMemoryBytes());
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void closingTheTextureClosesTheSourceThatItsLoadingThreadParses(TestTextures.Format format) throws Exception {
        AnimatedImageTestSupport.GatedSource source = new AnimatedImageTestSupport.GatedSource(format.fourFrames());
        ReadGate gate = new ReadGate();
        source.holdNextRead(gate);
        AnimatedImageTexture texture = this.create(format);
        try (LogCapture problems = LogCapture.problemsOf(AnimatedImageTexture.class, AnimatedFrameStream.class)) {
            Thread loader = new Thread(() -> texture.populate(() -> source, "image"), "Animated image test loader");
            loader.start();
            gate.awaitReached();

            texture.close();

            assertTrue(source.isClosed());
            gate.open();
            ReadGate.join(loader);
            assertNull(texture.stream.get());
            assertNull(texture.loadingSource);
            assertEquals(List.of(), problems.messages());
        }
    }

    @ParameterizedTest
    @EnumSource(TestTextures.Format.class)
    void textureThatGetsClosedAfterParsingClosesTheSourceOfItsNewStreamBeforeItDecodes(TestTextures.Format format) throws Exception {
        AnimatedImageTestSupport.MemorySource source = new AnimatedImageTestSupport.MemorySource(format.fourFrames());
        AnimatedImageTexture texture = this.create(format);
        AnimatedImage image = texture.readImage(source, "image");
        texture.closed.set(true);

        texture.applyImage(image, "image");

        assertTrue(source.isClosed());
        this.executor.runTasks();
        assertNull(texture.stream.get());
    }

    private void renderFor(@NotNull AnimatedImageTexture texture, long durationNanos) {
        for (long elapsed = 0L; elapsed < durationNanos; elapsed += STEP_NANOS) {
            this.render(texture);
            this.now += STEP_NANOS;
        }
    }

    private void render(@NotNull AnimatedImageTexture texture) {
        this.executor.runTasks();
        assertNotNull(texture.getResourceLocation());
    }

    /**
     * Renders the texture every 10 ms of the fake clock, until the animation is over or the renders ran out.
     */
    private void playUntilFinished(@NotNull AnimatedImageTexture texture, int maxRenders) {
        for (int render = 0; (render < maxRenders) && !texture.maxLoopsReached; render++) {
            this.render(texture);
            this.now += STEP_NANOS;
        }
    }

    @NotNull
    private AnimatedImageTexture create(@NotNull TestTextures.Format format) {
        AnimatedImageTexture texture = format.createTexture(this.executor, () -> this.now);
        this.textures.add(texture);
        return texture;
    }

    @NotNull
    private AnimatedImageTexture populate(@NotNull TestTextures.Format format, @NotNull AnimatedImageTestSupport.MemorySource source) {
        AnimatedImageTexture texture = this.create(format);
        texture.populate(() -> source, "image");
        return texture;
    }

    @NotNull
    private AnimatedImageTexture load(@NotNull TestTextures.Format format, @NotNull byte[] file) {
        AnimatedImageTexture texture = this.populate(format, new AnimatedImageTestSupport.MemorySource(file));
        this.executor.runTasks();
        return texture;
    }

    /**
     * Three 4x4 GIF frames of 20 ms with the given NETSCAPE loop count, or without loop extension if the count is negative.
     */
    @NotNull
    private static byte[] threeGifFrames(int loopCount) {
        GifTestFiles.Gif gif = GifTestFiles.gif(4, 4, TestTextures.GIF_COLORS);
        if (loopCount >= 0) gif.netscapeLoop(loopCount);
        gif.graphicControl(1, 2, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(4, 4, 0));
        gif.graphicControl(1, 2, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 1));
        gif.graphicControl(1, 2, GifTestFiles.NO_TRANSPARENCY).image(GifTestFiles.solidFrame(2, 2, 2).at(2, 2));
        return gif.end();
    }

}
