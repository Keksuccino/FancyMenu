package de.keksuccino.fancymenu.util.resource.resources.texture.afma;

import com.mojang.blaze3d.platform.NativeImage;
import de.keksuccino.fancymenu.util.resource.resources.texture.GatedZipChannel;
import de.keksuccino.fancymenu.util.resource.resources.texture.LogCapture;
import de.keksuccino.fancymenu.util.resource.resources.texture.ReadGate;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Closes and resets AFMA textures while their real loading and stream threads run, and checks what they release: closing releases the file right away,
 * like a profile switch needs it before it moves the files of the profile, the stream thread always releases the decoder once it stopped,
 * and only the render thread closes the reference canvas of block-inter frames.
 */
class AfmaTextureReleaseTest {

    private static final int FRAMES = 3;
    /** How many textures get closed. Their stream threads only stop right while closing decides who releases the decoder in a small part of them, so it takes many. **/
    private static final int CLOSES = 20_000;

    @TempDir
    Path directory;
    @Nullable
    private FileTexture fileTexture;

    @AfterEach
    void closeFileTexture() throws InterruptedException {
        if (this.fileTexture == null) return;
        Thread stream = this.fileTexture.streamThread;
        this.fileTexture.close();
        if (stream != null) ReadGate.join(stream);
    }

    @Test
    void closeReleasesTheFileWhileTheStreamThreadStillRuns() throws Exception {
        try (LogCapture problems = LogCapture.problemsOf(AfmaTexture.class, AfmaDecoder.class)) {
            FileTexture texture = this.loadFileTexture();
            GatedAfmaDecoder.GatedFile archiveFile = texture.requireDecoder().requireOpenedFile();
            texture.startTickerIfNeeded();
            Thread stream = texture.streamThread;
            assertNotNull(stream);
            awaitPrefetchedFrames(texture);

            texture.close();

            assertFalse(archiveFile.isOpen());
            ReadGate.join(stream);
            // The stream thread released the rest of the decoder once it stopped
            assertNull(texture.decoder);
            assertFalse(texture.isLoadingFailed());
            assertEquals(List.of(), problems.messages());
        }
    }

    @Test
    void closeWaitsForAReadOfTheStreamThreadAndReleasesTheFileRightAfterIt() throws Exception {
        try (LogCapture problems = LogCapture.problemsOf(AfmaTexture.class, AfmaDecoder.class)) {
            FileTexture texture = this.loadFileTexture();
            GatedAfmaDecoder decoder = texture.requireDecoder();
            GatedAfmaDecoder.GatedFile archiveFile = decoder.requireOpenedFile();
            // Loading cached the chunk of the first frame, so the stream thread has to read it from the file again
            decoder.clearPayloadCache();
            ReadGate gate = new ReadGate();
            archiveFile.readGate = gate;
            texture.startTickerIfNeeded();
            Thread stream = texture.streamThread;
            assertNotNull(stream);
            gate.awaitReached();

            Thread closer = new Thread(texture::close, "AFMA test closer");
            closer.start();
            ReadGate.awaitBlocked(closer);
            assertTrue(archiveFile.isOpen());
            gate.open();
            ReadGate.join(closer);

            assertFalse(archiveFile.isOpen());
            ReadGate.join(stream);
            assertFalse(archiveFile.wasReadAfterClose());
            assertNull(texture.decoder);
            assertFalse(texture.isLoadingFailed());
            assertEquals(List.of(), problems.messages());
        }
    }

    @Test
    void resetWhileTheStreamThreadReadsALegacyArchiveKeepsTheArchiveReadable() throws Exception {
        try (LogCapture problems = LogCapture.problemsOf(AfmaTexture.class, AfmaDecoder.class)) {
            Path file = AfmaTestFiles.writeLegacyZip(this.directory.resolve("legacy.afma"), FRAMES);
            FileTexture texture = this.fileTexture();
            AfmaTexture.populateTexture(texture, file.toFile(), file.toString());
            assertTrue(texture.isLoadingCompleted());
            GatedAfmaDecoder decoder = texture.requireDecoder();
            GatedZipChannel archive = decoder.requireOpenedZipChannel();
            // Loading cached the chunk of the first frame, so the stream thread has to read it from the archive again
            decoder.clearPayloadCache();
            ReadGate gate = new ReadGate();
            archive.readGate = gate;
            texture.startTickerIfNeeded();
            Thread stream = texture.streamThread;
            assertNotNull(stream);
            gate.awaitReached();

            try {
                texture.reset();
            } finally {
                gate.open();
            }
            ReadGate.join(stream);
            // The next render starts the stream of the reset
            texture.startTickerIfNeeded();
            awaitPrefetchedFrames(texture);

            assertTrue(archive.isOpen());
            assertFalse(texture.isLoadingFailed());
            assertEquals(List.of(), problems.messages());
        }
    }

    @Test
    void closeReleasesTheFileOfATextureThatIsStillLoading() throws Exception {
        try (LogCapture problems = LogCapture.problemsOf(AfmaTexture.class, AfmaDecoder.class)) {
            Path file = AfmaTestFiles.writeContainer(this.directory.resolve("noise.afma"), FRAMES);
            FileTexture texture = this.fileTexture();
            ReadGate gate = new ReadGate();
            texture.loadingGate = gate;
            Thread loader = new Thread(() -> AfmaTexture.populateTexture(texture, file.toFile(), file.toString()), "AFMA test loader");
            loader.start();
            gate.awaitReached();
            GatedAfmaDecoder decoder = texture.requireDecoder();
            GatedAfmaDecoder.GatedFile archiveFile = decoder.requireOpenedFile();
            assertTrue(archiveFile.isOpen());

            texture.close();

            assertFalse(archiveFile.isOpen());
            gate.open();
            ReadGate.join(loader);
            assertNull(texture.decoder);
            assertNull(texture.loadingDecoder);
            // The loading thread closed the rest of the decoder once it noticed that its file got released
            assertNull(decoder.getMetadata());
            assertTrue(texture.isLoadingFailed());
            assertEquals(List.of(), problems.messages());
        }
    }

    @Test
    void closedTextureNeverOpensItsFile() throws IOException {
        Path file = AfmaTestFiles.writeContainer(this.directory.resolve("noise.afma"), 1);
        FileTexture texture = this.fileTexture();
        texture.close();

        AfmaTexture.populateTexture(texture, file.toFile(), file.toString());

        assertNull(texture.createdDecoder);
        assertFalse(texture.isReady());
    }

    /**
     * Closing leaves releasing the decoder to a stream thread that still runs, so a stream thread that stops at the same moment must never miss it.
     */
    @Test
    void closingWhileTheStreamThreadStopsAlwaysReleasesTheDecoder() throws InterruptedException {
        for (int i = 0; i < CLOSES; i++) {
            StreamingTexture texture = new StreamingTexture();
            texture.startTickerIfNeeded();
            Thread stream = texture.streamThread;
            assertNotNull(stream);
            texture.awaitPreparedFrames();

            texture.close();

            ReadGate.join(stream);
            assertNull(texture.decoder, "Closing texture " + i + " didn't release its decoder");
        }
    }

    @Test
    void failingStreamThreadKeepsTheReferenceCanvasTheRenderThreadAppliesAFrameOnto() throws InterruptedException {
        try (NativeImage streamingCanvas = new NativeImage(2, 2, true)) {
            FailingStreamTexture texture = new FailingStreamTexture();
            // What applyPreparedFrame() does on the render thread for a block-inter frame, before it copies the tiles of the frame from the canvas
            NativeImage referenceCanvas = texture.ensureBlockInterReferenceCanvas(streamingCanvas);

            try (LogCapture ignored = LogCapture.problemsOf(AfmaTexture.class)) {
                texture.startTickerIfNeeded();
                Thread stream = texture.streamThread;
                assertNotNull(stream);
                ReadGate.join(stream);
            }
            assertTrue(texture.isLoadingFailed(), "The stream thread didn't fail");
            assertTrue(isAllocated(streamingCanvas, referenceCanvas), "The failing stream thread closed the reference canvas while the render thread applied a frame onto it");
            assertSame(referenceCanvas, texture.blockInterReferenceCanvas);

            texture.close();
            assertFalse(isAllocated(streamingCanvas, referenceCanvas), "Closing the texture didn't close the reference canvas");
        }
    }

    @Test
    void closingClosesTheReferenceCanvasRightAwayWhileTheStreamThreadStillReads() throws InterruptedException {
        try (NativeImage streamingCanvas = new NativeImage(2, 2, true)) {
            ReadGate read = new ReadGate();
            ReadingStreamTexture texture = new ReadingStreamTexture(read);
            NativeImage referenceCanvas = texture.ensureBlockInterReferenceCanvas(streamingCanvas);
            texture.startTickerIfNeeded();
            Thread stream = texture.streamThread;
            assertNotNull(stream);

            try {
                read.awaitReached();
                texture.close();
                // The stream thread still reads, so it releases the decoder once it stops, but the canvas got closed by the closing thread
                assertNotNull(texture.decoder);
                assertFalse(isAllocated(streamingCanvas, referenceCanvas), "Closing the texture left closing the reference canvas to the stream thread");
                assertNull(texture.blockInterReferenceCanvas);
            } finally {
                read.open();
            }

            ReadGate.join(stream);
            assertNull(texture.decoder, "The stream thread didn't release the decoder");
        }
    }

    @NotNull
    private FileTexture fileTexture() {
        this.fileTexture = new FileTexture();
        return this.fileTexture;
    }

    @NotNull
    private FileTexture loadFileTexture() throws IOException {
        Path file = AfmaTestFiles.writeContainer(this.directory.resolve("noise.afma"), FRAMES);
        FileTexture texture = this.fileTexture();
        AfmaTexture.populateTexture(texture, file.toFile(), file.toString());
        assertTrue(texture.isLoadingCompleted());
        return texture;
    }

    /**
     * Waits until the stream thread decoded frames ahead of playback, which it reads from the file.
     */
    private static void awaitPrefetchedFrames(@NotNull AfmaTexture texture) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(ReadGate.TIMEOUT_SECONDS);
        while (true) {
            synchronized (texture.streamStateLock) {
                if (texture.prefetchedFrames.size() >= 2) return;
            }
            if (texture.isLoadingFailed()) fail("The texture failed instead of decoding frames");
            if (System.nanoTime() > deadline) fail("The stream thread didn't decode any frames");
            Thread.sleep(1L);
        }
    }

    /**
     * If the reference canvas still holds its memory, checked by copying it onto the streaming canvas, like block-inter frames copy their tiles from it.
     * A closed image throws before its memory gets touched.
     */
    private static boolean isAllocated(@NotNull NativeImage streamingCanvas, @NotNull NativeImage referenceCanvas) {
        try {
            streamingCanvas.copyFrom(referenceCanvas);
            return true;
        } catch (IllegalStateException ex) {
            return false;
        }
    }

    /**
     * The real texture, reading its file with a decoder that can hold its loading at a gate. Nothing gets rendered, so playback never touches Minecraft.
     */
    private static final class FileTexture extends AfmaTexture {

        @Nullable
        private volatile ReadGate loadingGate;
        @Nullable
        private volatile GatedAfmaDecoder createdDecoder;

        @Override
        protected @NotNull AfmaDecoder createDecoder() {
            GatedAfmaDecoder decoder = new GatedAfmaDecoder(this.loadingGate);
            this.createdDecoder = decoder;
            return decoder;
        }

        @NotNull
        private GatedAfmaDecoder requireDecoder() {
            GatedAfmaDecoder decoder = this.createdDecoder;
            assertNotNull(decoder, "The texture didn't create a decoder");
            return decoder;
        }

    }

    /**
     * A decoded texture whose frames have no payloads, so its real stream thread prepares frames without reading anything. Nothing gets rendered, so playback never touches Minecraft.
     */
    private static final class StreamingTexture extends AfmaTexture {

        private volatile int preparedFrames;

        private StreamingTexture() {
            this.decoder = new AfmaDecoder();
            this.frameCount = 4;
            this.frameDelaysMs = new long[]{100L, 100L, 100L, 100L};
            this.decoded.set(true);
        }

        @Override
        @Nullable
        protected PreparedFrame prepareNextFrame(int generation) {
            boolean intro = this.decodeIntro;
            int index = this.decodeIndex;
            long delay = this.resolveFrameDelay(intro, index);
            if (!this.advanceDecodeCursor(generation)) return null;
            this.preparedFrames++;
            return new PreparedFrame(intro, index, delay, AfmaFrameDescriptor.full("frame"), null, null);
        }

        /**
         * Waits until the stream thread prepared the two frames that fill its queue. Spins instead of waiting for a signal, so the test closes the texture while the stream thread
         * still finishes its iteration, which makes it stop right while closing decides who releases the decoder far more often.
         */
        private void awaitPreparedFrames() {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(ReadGate.TIMEOUT_SECONDS);
            while (this.preparedFrames < 2) {
                if (System.nanoTime() > deadline) fail("The stream thread didn't prepare its frames");
                Thread.onSpinWait();
            }
        }

    }

    /**
     * A decoded texture whose real stream thread reads the payload of its full frame from a decoder without an open archive, so the read fails like an I/O error does.
     */
    private static final class FailingStreamTexture extends AfmaTexture {

        private FailingStreamTexture() {
            this.decoder = new AfmaDecoder();
            this.frameIndex = new AfmaFrameIndex(List.of(AfmaFrameDescriptor.full("frame")), List.of());
            this.frameCount = 1;
            this.frameDelaysMs = new long[]{100L};
            this.decoded.set(true);
        }

    }

    /**
     * A decoded texture whose real stream thread waits at a gate while it reads its first frame, like a slow disk.
     */
    private static final class ReadingStreamTexture extends AfmaTexture {

        @NotNull
        private final ReadGate read;

        private ReadingStreamTexture(@NotNull ReadGate read) {
            this.read = read;
            this.decoder = new AfmaDecoder();
            this.frameCount = 1;
            this.frameDelaysMs = new long[]{100L};
            this.decoded.set(true);
        }

        @Override
        @Nullable
        protected PreparedFrame prepareNextFrame(int generation) {
            this.read.pass();
            return null;
        }

    }

}
