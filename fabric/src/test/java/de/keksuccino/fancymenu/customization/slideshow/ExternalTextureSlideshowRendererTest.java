package de.keksuccino.fancymenu.customization.slideshow;

import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExternalTextureSlideshowRendererTest {

    /** Real ticks get {@link System#currentTimeMillis()}, so the slideshow's start has to be far after its initial last change of -1. */
    private static final long SLIDESHOW_START_MILLIS = 1_000_000L;
    private static final long FADE_MILLIS = (long) ExternalTextureSlideshowRenderer.FADE_DURATION_MILLIS;

    @TempDir
    Path slideshowDir;

    @Test
    void findPropertiesFileUsesPropertiesTxt() throws IOException {
        Path properties = writeProperties("properties.txt", "normal");

        assertEquals(properties.toFile(), findPropertiesFile());
    }

    @Test
    void findPropertiesFileFallsBackToDoubledTxtExtension() throws IOException {
        Path properties = writeProperties("properties.txt.txt", "doubled");

        assertEquals(properties.toFile(), findPropertiesFile());
    }

    @Test
    void findPropertiesFilePrefersPropertiesTxtOverDoubledTxtExtension() throws IOException {
        Path properties = writeProperties("properties.txt", "normal");
        writeProperties("properties.txt.txt", "doubled");

        assertEquals(properties.toFile(), findPropertiesFile());
    }

    @Test
    void findPropertiesFileSkipsFolderCalledPropertiesTxt() throws IOException {
        Files.createDirectory(this.slideshowDir.resolve("properties.txt"));
        Path properties = writeProperties("properties.txt.txt", "doubled");

        assertEquals(properties.toFile(), findPropertiesFile());
    }

    @Test
    void findPropertiesFileReturnsMissingFileWhenNoPropertiesExist() {
        assertFalse(findPropertiesFile().isFile());
    }

    @Test
    void rendererReadsNameFromDoubledTxtExtension() throws IOException {
        writeProperties("properties.txt.txt", "doubled");

        assertEquals("doubled", new ExternalTextureSlideshowRenderer(this.slideshowDir.toString()).getName());
    }

    @Test
    void rendererPrefersNameFromPropertiesTxt() throws IOException {
        writeProperties("properties.txt", "normal");
        writeProperties("properties.txt.txt", "doubled");

        assertEquals("normal", new ExternalTextureSlideshowRenderer(this.slideshowDir.toString()).getName());
    }

    @Test
    void rendererHasNoNameWithoutPropertiesFile() {
        assertNull(new ExternalTextureSlideshowRenderer(this.slideshowDir.toString()).getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "0.0", "-0.0", "-0.5", "-1", "NaN"})
    void rendererReplacesInvalidFadeSpeedWithDefault(String fadeSpeed) throws IOException {
        writeFadeSpeedProperties(fadeSpeed);

        assertEquals(1.0F, new ExternalTextureSlideshowRenderer(this.slideshowDir.toString()).fadeSpeed);
    }

    @ParameterizedTest
    @ValueSource(strings = {"0.01", "2.5", "5.0"})
    void rendererKeepsPositiveFadeSpeed(String fadeSpeed) throws IOException {
        writeFadeSpeedProperties(fadeSpeed);

        assertEquals(Float.parseFloat(fadeSpeed), new ExternalTextureSlideshowRenderer(this.slideshowDir.toString()).fadeSpeed);
    }

    @ParameterizedTest
    @ValueSource(floats = {0.0F, -0.0F, -1.0F, Float.NEGATIVE_INFINITY, Float.NaN})
    void setFadeSpeedReplacesInvalidSpeedWithDefault(float speed) {
        ExternalTextureSlideshowRenderer renderer = new ExternalTextureSlideshowRenderer(this.slideshowDir.toString());
        renderer.setFadeSpeed(3.0F);

        renderer.setFadeSpeed(speed);

        assertEquals(1.0F, renderer.fadeSpeed);
    }

    @ParameterizedTest
    @ValueSource(floats = {0.01F, 1.0F, 3.0F})
    void setFadeSpeedKeepsPositiveSpeed(float speed) {
        ExternalTextureSlideshowRenderer renderer = new ExternalTextureSlideshowRenderer(this.slideshowDir.toString());

        renderer.setFadeSpeed(speed);

        assertEquals(speed, renderer.fadeSpeed);
    }

    @ParameterizedTest
    @ValueSource(longs = {7L, 16L, 33L, 50L, 100L})
    void fadeTakesTheSameTimeAtEveryFrameRate(long frameMillis) {
        ExternalTextureSlideshowRenderer renderer = this.startFade(1.0F);
        long fadeStart = renderer.lastChange;

        long time = fadeStart;
        while (renderer.opacity > 0.0F) {
            time += frameMillis;
            renderer.tick(time);
            if (time < (fadeStart + FADE_MILLIS)) {
                assertEquals(1.0F - ((float) (time - fadeStart) / FADE_MILLIS), renderer.opacity, 0.0001F);
            }
        }

        assertTrue(time >= (fadeStart + FADE_MILLIS), "fade ended after " + (time - fadeStart) + " ms");
        assertTrue(time < (fadeStart + FADE_MILLIS + frameMillis), "fade ended after " + (time - fadeStart) + " ms");
    }

    @ParameterizedTest
    @ValueSource(floats = {0.5F, 1.0F, 2.0F})
    void fadeSpeedScalesFadeDuration(float fadeSpeed) {
        ExternalTextureSlideshowRenderer renderer = this.startFade(fadeSpeed);
        long fadeStart = renderer.lastChange;
        long fadeMillis = (long) (ExternalTextureSlideshowRenderer.FADE_DURATION_MILLIS / fadeSpeed);

        renderer.tick(fadeStart + (fadeMillis / 2));
        assertEquals(0.5F, renderer.opacity, 0.0001F);

        renderer.tick(fadeStart + fadeMillis - 1);
        assertTrue(renderer.opacity > 0.0F);
        assertNotNull(renderer.previous);

        renderer.tick(fadeStart + fadeMillis);
        assertEquals(0.0F, renderer.opacity);

        renderer.tick(fadeStart + fadeMillis + 1);
        assertNull(renderer.previous);
    }

    @Test
    void fadeEndsOnFirstFrameAfterLongPause() {
        ExternalTextureSlideshowRenderer renderer = this.startFade(1.0F);
        long fadeStart = renderer.lastChange;

        renderer.tick(fadeStart + 60_000L);

        assertEquals(0.0F, renderer.opacity);
    }

    @Test
    void nextImageIsNotHeldBackAtLowFrameRates() {
        ExternalTextureSlideshowRenderer renderer = this.startFade(1.0F);
        ResourceSupplier<ITexture> fadedIn = renderer.current;
        long fadeStart = renderer.lastChange;
        long durationMillis = 10_000L;
        long frameMillis = 100L;

        long time = fadeStart;
        while (renderer.current == fadedIn) {
            time += frameMillis;
            renderer.tick(time);
        }

        assertSame(fadedIn, renderer.previous);
        assertTrue(time <= (fadeStart + durationMillis + frameMillis), "next image came after " + (time - fadeStart) + " ms");
    }

    @Test
    void fadeOpacityStaysBetweenZeroAndOne() {
        // The system clock can move back
        assertEquals(1.0F, ExternalTextureSlideshowRenderer.getFadeOpacity(-1000L, 1.0F));
        assertEquals(0.0F, ExternalTextureSlideshowRenderer.getFadeOpacity(Long.MAX_VALUE, 1.0F));
        assertEquals(0.0F, ExternalTextureSlideshowRenderer.getFadeOpacity(0L, Float.POSITIVE_INFINITY));
        assertEquals(0.0F, ExternalTextureSlideshowRenderer.getFadeOpacity(1000L, Float.NaN));
    }

    /**
     * Returns a renderer with two images and an image duration of 10 seconds, that just changed from its first to its second image.
     */
    private ExternalTextureSlideshowRenderer startFade(float fadeSpeed) {
        ExternalTextureSlideshowRenderer renderer = new ExternalTextureSlideshowRenderer(this.slideshowDir.toString());
        renderer.images.add(ResourceSupplier.image("first.png"));
        renderer.images.add(ResourceSupplier.image("second.png"));
        renderer.setDuration(10.0D);
        renderer.setFadeSpeed(fadeSpeed);

        // The first image shows up without a fade, and stays for half the duration
        renderer.tick(SLIDESHOW_START_MILLIS);
        renderer.tick(SLIDESHOW_START_MILLIS + 5001L);

        assertSame(renderer.images.get(0), renderer.previous);
        assertSame(renderer.images.get(1), renderer.current);
        assertEquals(1.0F, renderer.opacity);
        return renderer;
    }

    private File findPropertiesFile() {
        return ExternalTextureSlideshowRenderer.findPropertiesFile(this.slideshowDir.toString());
    }

    private Path writeProperties(String fileName, String slideshowName) throws IOException {
        String properties = "type = slideshow\n\nslideshow-meta {\n  name = " + slideshowName + "\n}\n";
        return Files.writeString(this.slideshowDir.resolve(fileName), properties, StandardCharsets.UTF_8);
    }

    private void writeFadeSpeedProperties(String fadeSpeed) throws IOException {
        String properties = "type = slideshow\n\nslideshow-meta {\n  name = slides\n  fadespeed = " + fadeSpeed + "\n}\n";
        Files.writeString(this.slideshowDir.resolve("properties.txt"), properties, StandardCharsets.UTF_8);
    }

}
