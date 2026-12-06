package de.keksuccino.fancymenu.customization.slideshow;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SlideshowHandlerTest {

    @TempDir
    Path slideshowsDir;

    @AfterEach
    void clearSlideshows() throws IOException {
        SlideshowHandler.updateSlideshows(Files.createTempDirectory(this.slideshowsDir, "empty").toFile());
    }

    @Test
    void loadsSlideshowWithPropertiesTxt() throws IOException {
        createSlideshow("normal_folder", "properties.txt", "normal");

        SlideshowHandler.updateSlideshows(this.slideshowsDir.toFile());

        assertEquals(List.of("normal"), SlideshowHandler.getSlideshowNames());
    }

    @Test
    void loadsSlideshowWithDoubledTxtExtension() throws IOException {
        createSlideshow("doubled_folder", "properties.txt.txt", "doubled");

        SlideshowHandler.updateSlideshows(this.slideshowsDir.toFile());

        assertEquals(List.of("doubled"), SlideshowHandler.getSlideshowNames());
    }

    @Test
    void skipsSlideshowWithoutPropertiesFile() throws IOException {
        Files.createDirectories(this.slideshowsDir.resolve("no_properties").resolve("images"));

        SlideshowHandler.updateSlideshows(this.slideshowsDir.toFile());

        assertTrue(SlideshowHandler.getSlideshowNames().isEmpty());
    }

    @Test
    void reloadDropsSlideshowsThatAreGone() throws IOException {
        Path slideshow = createSlideshow("doubled_folder", "properties.txt.txt", "doubled");
        SlideshowHandler.updateSlideshows(this.slideshowsDir.toFile());

        Files.delete(slideshow.resolve("properties.txt.txt"));
        SlideshowHandler.updateSlideshows(this.slideshowsDir.toFile());

        assertTrue(SlideshowHandler.getSlideshowNames().isEmpty());
    }

    private Path createSlideshow(String folderName, String propertiesFileName, String slideshowName) throws IOException {
        Path slideshow = this.slideshowsDir.resolve(folderName);
        Files.createDirectories(slideshow.resolve("images"));
        String properties = "type = slideshow\n\nslideshow-meta {\n  name = " + slideshowName + "\n}\n";
        Files.writeString(slideshow.resolve(propertiesFileName), properties, StandardCharsets.UTF_8);
        return slideshow;
    }

}
