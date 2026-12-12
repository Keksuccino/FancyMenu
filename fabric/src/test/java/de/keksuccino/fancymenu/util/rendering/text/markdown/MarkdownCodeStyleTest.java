package de.keksuccino.fancymenu.util.rendering.text.markdown;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownStyle;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers how code looks: the background of inline code, the fixed-width cells of code blocks, and the font of code with the characters it has.
 */
class MarkdownCodeStyleTest {

    private static final int CHAR_WIDTH = 6;
    private static final String TEXT = "plain `inline` text\n```\nblock\n```";

    @ParameterizedTest
    @ValueSource(strings = {"text with `code` in it", "- item with `code`", "- item\n  - nested item with `code`", "> quote with `code`", "# headline with `code`"})
    void backgroundOfInlineCodeSurroundsTheTextOfItsCodeSpan(String text) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 2000);
        renderer.setBulletListSpacing(7);
        renderer.setX(30).setY(50);
        renderer.tick();
        MarkdownTextFragment code = renderer.fragmentContaining("code");

        float top = MarkdownCodePainter.getInlineTop(code);

        assertTrue(top <= code.getTextY(), "the background starts below the top of its text");
        assertTrue((code.getTextY() - top) <= 2.0F, "the background starts too far above its text");
        assertEquals(code.getTextY() + code.getTextHeight(), MarkdownCodePainter.getInlineBottom(code));
    }

    @Test
    void fixedWidthPutsEveryCharacterOfACodeBlockIntoACell() {
        MarkdownTestRenderer renderer = pixelRenderer("```\nab  cd e\n```\n`ab  cd`");
        MarkdownTextFragment block = renderer.fragmentContaining("ab");
        assertTrue(block.hasFixedWidthCells());
        assertFalse(renderer.fragments.get(renderer.fragments.size() - 1).hasFixedWidthCells());
        assertEquals("ab  ", block.text);

        // Cells are as wide as the letter "m" unless the style says otherwise
        assertEquals(4 * CHAR_WIDTH, block.unscaledTextWidth);

        renderer.getStyle().codeBlockCellWidth.set(8.0F);
        renderer.tick();
        block = renderer.fragmentContaining("ab");

        assertEquals(4 * 8, block.unscaledTextWidth);
        assertEquals(2 * 8, renderer.fragmentContaining("cd").unscaledTextWidth - 8);
        MarkdownFixedWidthText text = block.getFixedWidthText();
        // Characters that are narrower than their cell get centered in it, each with a draw call of its own. Spaces need none.
        assertEquals(2, text.getRunCount());
        assertEquals("a", text.getRun(0).getString());
        assertEquals(1.0F, text.getRunOffset(0));
        assertEquals("b", text.getRun(1).getString());
        assertEquals(9.0F, text.getRunOffset(1));
        assertEquals(2, renderer.parses);
    }

    @Test
    void charactersThatFillTheirCellsShareOneDrawCall() {
        MarkdownTestRenderer renderer = pixelRenderer("```\nabcdef  gh\n```");
        MarkdownTextFragment block = renderer.fragmentContaining("abcdef");

        MarkdownFixedWidthText text = block.getFixedWidthText();

        assertEquals(1, text.getRunCount());
        assertEquals("abcdef", text.getRun(0).getString());
        assertEquals(0.0F, text.getRunOffset(0));
        assertEquals(renderer.getStyle().codeBlockTextColor.argb() & 0xFFFFFF, rgb(text.getRun(0)));
        // The text stays cached until something it gets built from changes
        assertSame(text, block.getFixedWidthText());
        renderer.getStyle().codeBlockTextColor.set(null);
        assertFalse(text == block.getFixedWidthText());
        assertNull(block.getFixedWidthText().getRun(0).getStyle().getColor());
    }

    @Test
    void codeBlockWithoutFixedWidthMeasuresItsTextLikeAllOtherText() {
        MarkdownTestRenderer renderer = pixelRenderer("```\nabc\n```");
        renderer.getStyle().codeBlockCellWidth.set(8.0F);
        renderer.getStyle().codeBlockFixedWidth.set(false);
        renderer.tick();

        assertFalse(renderer.fragmentContaining("abc").hasFixedWidthCells());
        assertEquals(3 * CHAR_WIDTH, renderer.fragmentContaining("abc").unscaledTextWidth);
    }

    @ParameterizedTest
    @EnumSource(MarkdownLook.class)
    void codeFontIsAnOptionOfEveryLook(MarkdownLook look) {
        MarkdownTestRenderer renderer = renderer(TEXT, look);
        Object codeFont = font(renderer.getStyle().codeFont.get());

        assertEquals(look == MarkdownLook.PIXEL, renderer.getStyle().codeFont.isSet());
        assertEquals(codeFont, renderer.fragmentContaining("inline").getRenderComponent().getStyle().getFont());
        assertEquals(codeFont, renderer.fragmentContaining("block").getRenderComponent().getStyle().getFont());
        assertEquals(font(null), renderer.fragmentContaining("plain").getRenderComponent().getStyle().getFont());
        assertEquals(font(null), renderer.fragmentContaining("text").getRenderComponent().getStyle().getFont());

        Identifier mono = Identifier.fromNamespaceAndPath("test", "mono");
        int parses = renderer.parses;
        renderer.getStyle().codeFont.set(mono);
        renderer.tick();

        // Another font has other widths, so the text gets measured again
        assertEquals(parses + 1, renderer.parses);
        assertEquals(font(mono), renderer.fragmentContaining("inline").getRenderComponent().getStyle().getFont());
        assertEquals(font(mono), renderer.fragmentContaining("block").getRenderComponent().getStyle().getFont());

        renderer.getStyle().codeFont.set(null);
        renderer.tick();

        assertEquals(font(null), renderer.fragmentContaining("inline").getRenderComponent().getStyle().getFont());
    }

    @Test
    void charactersTheCodeFontDoesNotHaveKeepTheTextFont() {
        MarkdownTestRenderer renderer = renderer("a `ab\u00E4\u00F6cd\u4E2D` b", MarkdownLook.PIXEL);
        MarkdownTextFragment code = renderer.fragmentContaining("ab");
        Component component = code.getRenderComponent();
        Object codeFont = font(MarkdownStyle.PIXEL_CODE_FONT);

        assertEquals("ab\u00E4\u00F6cd\u4E2D ", code.text);
        assertEquals(code.text, component.getString());
        assertEquals(List.of("ab|" + codeFont, "\u00E4\u00F6|" + font(null), "cd|" + codeFont, "\u4E2D|" + font(null), " |" + codeFont), fontRuns(component));
        // Every part keeps the color of code
        component.visitUnbounded((style, text) -> {
            assertEquals(renderer.getStyle().inlineCodeTextColor.argb() & 0xFFFFFF, rgb(style));
            return Optional.empty();
        }, Style.EMPTY);
        assertEquals(code.text.length() * CHAR_WIDTH, code.unscaledTextWidth);
        // Code that the code font has all characters of is one text
        Component complete = renderer("a `x = y[0];` b", MarkdownLook.PIXEL).fragmentContaining("x").getRenderComponent();
        assertTrue(complete.getSiblings().isEmpty());
        assertEquals(codeFont, complete.getStyle().getFont());
    }

    @Test
    void codeFontThatHasNoCharactersLeavesCodeInTheTextFont() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("a `code` b", 400);
        renderer.fontCoverage = MarkdownFontCoverage.fromDefinitions(List.of());
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.tick();

        assertEquals(List.of("code |" + font(null)), fontRuns(renderer.fragmentContaining("code").getRenderComponent()));
    }

    @Test
    void cellsOfACodeBlockDrawCharactersTheCodeFontDoesNotHaveInTheTextFont() {
        MarkdownTestRenderer renderer = renderer("```\nab\u00E4cd\n```", MarkdownLook.PIXEL);
        MarkdownTextFragment code = renderer.fragmentContaining("ab");
        MarkdownFixedWidthText cells = code.getFixedWidthText();
        Object codeFont = font(MarkdownStyle.PIXEL_CODE_FONT);

        assertTrue(code.hasFixedWidthCells());
        assertEquals(3, cells.getRunCount());
        assertEquals("ab", cells.getRun(0).getString());
        assertEquals(codeFont, cells.getRun(0).getStyle().getFont());
        assertEquals("\u00E4", cells.getRun(1).getString());
        assertEquals(font(null), cells.getRun(1).getStyle().getFont());
        assertEquals("cd", cells.getRun(2).getString());
        assertEquals(codeFont, cells.getRun(2).getStyle().getFont());
        // Every character stands in its cell, whatever font it has
        assertEquals(0.0F, cells.getRunOffset(0));
        assertEquals(2.0F * CHAR_WIDTH, cells.getRunOffset(1));
        assertEquals(3.0F * CHAR_WIDTH, cells.getRunOffset(2));
        assertEquals(5.0F * CHAR_WIDTH, code.unscaledTextWidth);
    }

    /**
     * Fixed-width cells and the widths of code rely on every glyph of the code font having the same advance.
     */
    @Test
    void codeFontOfThePixelLookIsAMonospacedBitmapFontWithThePrintableCharactersOfAscii() throws IOException {
        Path definition = assets().resolve("font").resolve(MarkdownStyle.PIXEL_CODE_FONT.getPath() + ".json");
        JsonArray providers = JsonParser.parseString(Files.readString(definition, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("providers");
        assertEquals(1, providers.size());
        JsonObject provider = providers.get(0).getAsJsonObject();
        JsonArray rows = provider.getAsJsonArray("chars");
        StringBuilder characters = new StringBuilder();
        for (JsonElement row : rows) characters.append(row.getAsString());
        StringBuilder printableAscii = new StringBuilder();
        for (char c = ' '; c <= '~'; c++) printableAscii.append(c);

        // Every Minecraft version loads bitmap fonts with these fields
        assertEquals("bitmap", provider.get("type").getAsString());
        assertTrue(provider.has("height") && provider.has("ascent"));
        assertEquals(printableAscii + "\u0000", characters.toString());

        String file = provider.get("file").getAsString();
        BufferedImage texture = ImageIO.read(assets().resolve("textures").resolve(file.substring(file.indexOf(':') + 1)).toFile());
        int columns = rows.get(0).getAsString().length();
        int slotWidth = texture.getWidth() / columns;
        int slotHeight = texture.getHeight() / rows.size();
        assertEquals(provider.get("height").getAsInt(), slotHeight);
        assertEquals(0, texture.getWidth() % columns);
        for (int row = 0; row < rows.size(); row++) {
            String rowCharacters = rows.get(row).getAsString();
            assertEquals(columns, rowCharacters.length());
            for (int column = 0; column < columns; column++) {
                char character = rowCharacters.charAt(column);
                int rightmost = -1;
                int visiblePixels = 0;
                for (int x = 0; x < slotWidth; x++) {
                    for (int y = 0; y < slotHeight; y++) {
                        int alpha = texture.getRGB((column * slotWidth) + x, (row * slotHeight) + y) >>> 24;
                        if (alpha != 0) rightmost = Math.max(rightmost, x);
                        if (alpha == 255) visiblePixels++;
                        // A pixel either is a part of the glyph or the one that only sets its advance
                        assertTrue((alpha == 0) || (alpha == 255) || ((alpha == 1) && (x == 4)), "pixel of '" + character + "' with alpha " + alpha);
                    }
                }
                if (character == 0) {
                    assertEquals(-1, rightmost);
                    continue;
                }
                // Minecraft gives a bitmap glyph the advance of its rightmost pixel that is not fully transparent, plus one
                assertEquals(4, rightmost, "rightmost pixel of '" + character + "'");
                assertEquals(character != ' ', visiblePixels > 0, "pixels of '" + character + "'");
            }
        }
    }

    @Test
    void bitmapAndSpaceProvidersOfAllResourcePacksHaveTheCharactersTheyList() {
        MarkdownFontCoverage bitmap = coverage("{\"providers\":[{\"type\":\"bitmap\",\"file\":\"test:font.png\",\"ascent\":7,\"chars\":[\"ab\\u0000\",\"cd\uD83D\uDE00\"]}]}");
        MarkdownFontCoverage space = coverage("{\"providers\":[{\"type\":\"space\",\"advances\":{\" \":4,\"\\u200c\":0}},{\"type\":\"minecraft:bitmap\",\"chars\":[\"a\"]}]}");
        MarkdownFontCoverage packs = MarkdownFontCoverage.fromDefinitions(List.of(definition("{\"providers\":[{\"type\":\"bitmap\",\"chars\":[\"a\"]}]}"), definition("{\"providers\":[{\"type\":\"bitmap\",\"chars\":[\"b\"]}]}")));

        assertTrue(bitmap.has('a'));
        assertTrue(bitmap.has('d'));
        assertTrue(bitmap.has(0x1F600));
        assertFalse(bitmap.has('e'));
        // The character that marks an empty slot of the texture is no character of the font
        assertFalse(bitmap.has(0));
        assertTrue(bitmap.hasAll("abcd"));
        assertTrue(bitmap.hasAll(""));
        assertFalse(bitmap.hasAll("abe"));
        assertTrue(space.has(' '));
        assertTrue(space.has(0x200C));
        assertTrue(space.has('a'));
        assertFalse(space.has('b'));
        assertTrue(packs.hasAll("ab"));
        assertFalse(packs.has('c'));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"providers\":[{\"type\":\"bitmap\",\"chars\":[\"a\"]},{\"type\":\"ttf\",\"file\":\"test:font.ttf\"}]}",
            "{\"providers\":[{\"type\":\"reference\",\"id\":\"minecraft:default\"}]}",
            "{\"providers\":[{\"type\":\"unihex\",\"hex_file\":\"test:font.zip\"}]}",
            "{\"providers\":[{\"type\":\"legacy_unicode\",\"sizes\":\"minecraft:font/glyph_sizes.bin\",\"template\":\"minecraft:font/unicode_page_%s.png\"}]}",
            // Definitions that can not get read
            "{\"providers\":[{\"chars\":[\"a\"]}]}",
            "{\"providers\":[{\"type\":\"bitmap\"}]}",
            "{\"providers\":{\"type\":\"bitmap\"}}",
            "{\"providers\":[\"bitmap\"]}"
    })
    void fontWithAProviderThatDoesNotListItsCharactersHasEveryCharacter(String definition) {
        MarkdownFontCoverage coverage = coverage(definition);

        assertSame(MarkdownFontCoverage.EVERYTHING, coverage);
        assertTrue(coverage.hasAll("anything \u00E4\u4E2D"));
    }

    @Test
    void fontWithoutProvidersHasNoCharacters() {
        assertFalse(MarkdownFontCoverage.fromDefinitions(List.of()).has('a'));
        assertFalse(coverage("{}").has('a'));
        assertFalse(coverage("{\"providers\":[]}").has(' '));
    }

    /**
     * The font that a style gets for the given font of a Markdown style, which is the default font for NULL.
     */
    @NotNull
    private static Object font(@Nullable Identifier font) {
        return (font == null) ? FontDescription.DEFAULT : new FontDescription.Resource(font);
    }

    private static MarkdownTestRenderer renderer(String text, MarkdownLook look) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(look);
        renderer.tick();
        return renderer;
    }

    private static MarkdownTestRenderer pixelRenderer(String text) {
        return renderer(text, MarkdownLook.PIXEL);
    }

    /**
     * Returns the parts of the component that follow each other with another font, as "text|font".
     */
    private static List<String> fontRuns(Component component) {
        List<String> runs = new ArrayList<>();
        component.visitUnbounded((style, text) -> {
            if (!text.isEmpty()) runs.add(text + "|" + style.getFont());
            return Optional.empty();
        }, Style.EMPTY);
        return runs;
    }

    private static MarkdownFontCoverage coverage(String definition) {
        return MarkdownFontCoverage.fromDefinitions(List.of(definition(definition)));
    }

    private static JsonObject definition(String json) {
        return JsonParser.parseString(json).getAsJsonObject();
    }

    private static Path assets() {
        Path current = Path.of("").toAbsolutePath().normalize();
        while (current != null) {
            if (Files.isRegularFile(current.resolve("settings.gradle")) || Files.isRegularFile(current.resolve("settings.gradle.kts"))) {
                return current.resolve("common/src/main/resources/assets").resolve(MarkdownStyle.PIXEL_CODE_FONT.getNamespace());
            }
            current = current.getParent();
        }
        throw new IllegalStateException("Repository root not found");
    }

}
