package de.keksuccino.fancymenu.util.rendering.text.markdown;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import de.keksuccino.fancymenu.util.rendering.ui.theme.UITheme;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.jetbrains.annotations.NotNull;
import java.util.ArrayList;
import java.util.List;

/**
 * A {@link MarkdownRenderer} for tests that works without a running game: it measures text with a fixed width per character,
 * and counts how often it parses its text, lays out its lines and measures the text of a fragment.<br>
 * Tests of other packages can build one to test what they do with a renderer through its public methods.<br>
 * The static helpers parse texts with a renderer whose characters are one pixel wide, so the width of a fragment is the length of its text.
 */
public final class MarkdownTestRenderer extends MarkdownRenderer {

    /** Every character is one pixel wide. It keeps no measured texts, so parsing long texts allocates nothing for the test. */
    static final TestFont PARSER_FONT = new TestFont(1, false);

    /** The UI theme the colors of the neutral look follow. Tests change its colors to act like a theme switch. */
    public final UITheme theme = new UITheme("test", "test");
    /** The characters every font of Minecraft has in this renderer, which are the printable characters of ASCII unless a test sets other ones. */
    MarkdownFontCoverage fontCoverage = fontWithCharacters(" !\"#$%&'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~");
    int parses = 0;
    int layouts = 0;
    /** The revision of the variables this renderer sees. Tests increase it to act like a variable change, which never touches FancyMenu's real variables. */
    long variablesRevision = 0L;
    /** How often the renderer read {@link #variablesRevision}. */
    int variablesRevisionReads = 0;

    public MarkdownTestRenderer() {
        this(new MarkdownTestRenderer[1]);
    }

    private MarkdownTestRenderer(MarkdownTestRenderer[] self) {
        // The suppliers get asked after the renderer got built, which is when the fields of this renderer exist
        super(new TestFont(6, true), () -> self[0].theme, () -> {
            self[0].variablesRevisionReads++;
            return self[0].variablesRevision;
        });
        self[0] = this;
        // Fonts get read from the resources of the game, so every font of a test has the characters of this definition
        this.textFont.fontCoverage = font -> this.fontCoverage;
    }

    MarkdownTestRenderer(@NotNull String text, float optimalWidth) {
        this();
        this.setText(text);
        this.setOptimalWidth(optimalWidth);
    }

    @Override
    protected void rebuildFragments() {
        this.parses++;
        super.rebuildFragments();
    }

    @Override
    protected void rebuildLines() {
        this.layouts++;
        super.rebuildLines();
    }

    /**
     * Returns a renderer with the default settings, whose characters are one pixel wide. Tests switch on the syntax that is off by default on it.
     */
    @NotNull
    static MarkdownRenderer parserRenderer() {
        return new MarkdownRenderer(PARSER_FONT);
    }

    @NotNull
    static List<MarkdownTextFragment> parse(@NotNull String text) {
        return parse(parserRenderer(), text);
    }

    /**
     * Parses the text with the settings of the given renderer.
     */
    @NotNull
    static List<MarkdownTextFragment> parse(@NotNull MarkdownRenderer renderer, @NotNull String text) {
        return MarkdownParser.parse(renderer, text, true);
    }

    /**
     * Returns the characters of a bitmap font that has the given characters.
     */
    @NotNull
    static MarkdownFontCoverage fontWithCharacters(@NotNull String characters) {
        JsonArray rows = new JsonArray();
        rows.add(characters);
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.add("chars", rows);
        JsonArray providers = new JsonArray();
        providers.add(provider);
        JsonObject definition = new JsonObject();
        definition.add("providers", providers);
        return MarkdownFontCoverage.fromDefinitions(List.of(definition));
    }

    @NotNull
    TestFont testFont() {
        return (TestFont) this.font;
    }

    @NotNull
    MarkdownTextFragment fragmentContaining(@NotNull String text) {
        return fragmentContaining(this.fragments, text);
    }

    @NotNull
    static MarkdownTextFragment fragmentContaining(@NotNull List<MarkdownTextFragment> fragments, @NotNull String text) {
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.text.contains(text)) return fragment;
        }
        throw new AssertionError("Missing fragment containing: " + text);
    }

    @NotNull
    MarkdownTextFragment tableFragment(int index) {
        return tableFragment(this.fragments, index);
    }

    @NotNull
    static MarkdownTextFragment tableFragment(@NotNull List<MarkdownTextFragment> fragments, int index) {
        int found = 0;
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment.isTable() && (found++ == index)) return fragment;
        }
        throw new AssertionError("Missing table fragment: " + index);
    }

    @NotNull
    static List<String> texts(@NotNull List<MarkdownTextFragment> fragments) {
        List<String> texts = new ArrayList<>();
        for (MarkdownTextFragment fragment : fragments) texts.add(fragment.text);
        return texts;
    }

    @NotNull
    static String joinText(@NotNull List<MarkdownTextFragment> fragments) {
        StringBuilder joined = new StringBuilder();
        for (MarkdownTextFragment fragment : fragments) joined.append(fragment.text);
        return joined.toString();
    }

    /**
     * The RGB color of the component, without the alpha bits that some Minecraft versions keep in text colors.
     */
    static int rgb(@NotNull Component component) {
        return rgb(component.getStyle());
    }

    static int rgb(@NotNull Style style) {
        if (style.getColor() == null) throw new AssertionError("The style has no color");
        return style.getColor().getValue() & 0xFFFFFF;
    }

    static final class TestFont extends Font {

        int charWidth;
        /**
         * The width of every character of a script without spaces between words, like a Han ideograph or a Kana, which fonts make wider than Latin letters.
         * They are as wide as all other characters while this is 0.
         */
        int spacelessCharWidth = 0;
        private final boolean recordMeasuredTexts;
        /** The texts of all fragments that got measured, in order, if the font records them. */
        final List<String> measuredFragmentTexts = new ArrayList<>();

        private TestFont(int charWidth, boolean recordMeasuredTexts) {
            super(identifier -> null, false);
            this.charWidth = charWidth;
            this.recordMeasuredTexts = recordMeasuredTexts;
        }

        @Override
        public int width(String text) {
            int width = text.length() * this.charWidth;
            if (this.spacelessCharWidth != 0) {
                for (int i = 0; i < text.length(); i++) {
                    if (MarkdownLineBreaks.isSpaceless(text.charAt(i))) width += this.spacelessCharWidth - this.charWidth;
                }
            }
            return width;
        }

        @Override
        public int width(FormattedText text) {
            String string = text.getString();
            if (this.recordMeasuredTexts) this.measuredFragmentTexts.add(string);
            return this.width(string);
        }

    }

}
