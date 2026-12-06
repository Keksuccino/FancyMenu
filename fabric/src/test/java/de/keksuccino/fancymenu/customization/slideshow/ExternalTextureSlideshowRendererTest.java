package de.keksuccino.fancymenu.customization.slideshow;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExternalTextureSlideshowRendererTest {

    @TempDir
    Path slideshowDir;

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

    private void writeFadeSpeedProperties(String fadeSpeed) throws IOException {
        String properties = "type = slideshow\n\nslideshow-meta {\n  name = slides\n  fadespeed = " + fadeSpeed + "\n}\n";
        Files.writeString(this.slideshowDir.resolve("properties.txt"), properties, StandardCharsets.UTF_8);
    }

}
