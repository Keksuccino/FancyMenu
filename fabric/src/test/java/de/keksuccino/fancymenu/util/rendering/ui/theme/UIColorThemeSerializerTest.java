package de.keksuccino.fancymenu.util.rendering.ui.theme;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.Color;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class UIColorThemeSerializerTest {

    @TempDir
    Path tempDir;

    @Test
    void themeWithoutIdentifierIsRejected() {
        assertNull(UIColorThemeSerializer.deserializeTheme("{\"display_name\": \"Theme Name\"}"));
    }

    @Test
    void themeWithNullIdentifierIsRejected() {
        assertNull(UIColorThemeSerializer.deserializeTheme("{\"identifier\": null, \"display_name\": \"Theme Name\"}"));
    }

    @Test
    void themeWithBlankIdentifierIsRejected() {
        assertNull(UIColorThemeSerializer.deserializeTheme("{\"identifier\": \"\", \"display_name\": \"Theme Name\"}"));
        assertNull(UIColorThemeSerializer.deserializeTheme("{\"identifier\": \"   \", \"display_name\": \"Theme Name\"}"));
    }

    @Test
    void emptyThemeJsonIsRejected() {
        assertNull(UIColorThemeSerializer.deserializeTheme(""));
        assertNull(UIColorThemeSerializer.deserializeTheme("null"));
    }

    @Test
    void themeFileWithoutIdentifierIsRejected() throws IOException {
        File file = this.writeThemeFile("{\"display_name\": \"Theme Name\", \"error_color\": {\"hex\": \"#FF0000\"}}");
        assertNull(UIColorThemeSerializer.deserializeThemeFromFile(file));
    }

    @Test
    void themeWithoutDisplayNameUsesIdentifierAsDisplayName() {
        UITheme theme = UIColorThemeSerializer.deserializeTheme("{\"identifier\": \"custom_theme\"}");
        assertNotNull(theme);
        assertEquals("custom_theme", theme.getIdentifier());
        assertEquals("custom_theme", theme.display_name);
    }

    @Test
    void themeWithBlankDisplayNameUsesIdentifierAsDisplayName() {
        UITheme theme = UIColorThemeSerializer.deserializeTheme("{\"identifier\": \"custom_theme\", \"display_name\": \" \"}");
        assertNotNull(theme);
        assertEquals("custom_theme", theme.display_name);
    }

    @Test
    void validThemeFileKeepsItsValues() throws IOException {
        File file = this.writeThemeFile("{\"identifier\": \"custom_theme\", \"display_name\": \"Theme Name\", \"error_color\": {\"hex\": \"#FF0000\"}}");
        UITheme theme = UIColorThemeSerializer.deserializeThemeFromFile(file);
        assertNotNull(theme);
        assertEquals("custom_theme", theme.getIdentifier());
        assertEquals("Theme Name", theme.display_name);
        assertEquals(new Color(255, 0, 0).getRGB(), theme.error_color.getColorInt());
    }

    @Test
    void serializedThemeCanBeReadBack() {
        String json = UIColorThemeSerializer.serializeTheme(new UITheme("custom_theme", "Theme Name"));
        assertNotNull(json);
        UITheme theme = UIColorThemeSerializer.deserializeTheme(json);
        assertNotNull(theme);
        assertEquals("custom_theme", theme.getIdentifier());
        assertEquals("Theme Name", theme.display_name);
    }

    private File writeThemeFile(String json) throws IOException {
        Path file = this.tempDir.resolve("custom_theme.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file.toFile();
    }

}
