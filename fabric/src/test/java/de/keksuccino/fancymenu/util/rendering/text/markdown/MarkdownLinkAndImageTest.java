package de.keksuccino.fancymenu.util.rendering.text.markdown;

import de.keksuccino.fancymenu.util.file.type.FileMediaType;
import de.keksuccino.fancymenu.util.rendering.AspectRatio;
import de.keksuccino.fancymenu.util.rendering.DrawableColor;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownImageAlignment;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownLook;
import de.keksuccino.fancymenu.util.rendering.text.markdown.style.MarkdownUnderlineMode;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.texture.ITexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.InputStream;
import java.util.List;

import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.fragmentContaining;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.joinText;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.parse;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.rgb;
import static de.keksuccino.fancymenu.util.rendering.text.markdown.MarkdownTestRenderer.tableFragment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers hyperlinks, text click and hover events, and images: how the parser finds them, how links look and react to the mouse,
 * and how big images get.<br>
 * The comments show the Markdown source without the escaping of the Java strings.
 */
class MarkdownLinkAndImageTest {

    private static final int CHAR_WIDTH = 6;
    private static final String WIDE_WORD = "a".repeat(60);

    @Test
    void hyperlinkFragmentsShareOneHyperlinkAndHideItsTarget() {
        List<MarkdownTextFragment> fragments = parse("see [two words](https://example.invalid/a?b=1) now");
        MarkdownTextFragment first = fragmentContaining(fragments, "two");
        MarkdownTextFragment second = fragmentContaining(fragments, "words");

        assertNotNull(first.hyperlink);
        assertSame(first.hyperlink, second.hyperlink);
        assertEquals("https://example.invalid/a?b=1", first.hyperlink.link);
        assertEquals(List.of(first, second), first.hyperlink.hyperlinkFragments);
        assertNull(fragmentContaining(fragments, "see").hyperlink);
        assertNull(fragmentContaining(fragments, "now").hyperlink);
        assertEquals("see two words now", joinText(fragments));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "[label](target", "[label]target)", "[label] (target)", "[la]bel](target)", "[label](tar(get)", "[label](tar]get)", "[label\n](target)", "[label](tar\nget)",
            "[la[bel", "[", "[]", "](",
            // A round bracket of the target that never closes
            "[label](a(b)", "[label](a((b)c)", "[label](a(b]c))", "[label](a(b\nc))"
    })
    void invalidHyperlinksStayText(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        for (MarkdownTextFragment fragment : fragments) {
            assertNull(fragment.hyperlink);
            assertNull(fragment.clickEvent);
            assertNull(fragment.hoverEvent);
        }
        assertEquals(text.replace("\n", ""), joinText(fragments));
    }

    @Test
    void manyUnclosedBracketsBeforeAHyperlinkDoNotBreakIt() {
        List<MarkdownTextFragment> fragments = parse("[a [b [c] [d](target) [e");
        MarkdownTextFragment link = fragmentContaining(fragments, "d");

        assertNotNull(link.hyperlink);
        assertEquals("target", link.hyperlink.link);
        assertEquals("[a [b [c] d [e", joinText(fragments));
    }

    @Test
    void clickAndHoverTargetsCreateTextEventsInsteadOfHyperlinks() {
        List<MarkdownTextFragment> fragments = parse("[first](click:open_settings) [second](HOVER: tip ) [third](click:) [fourth](click:event(1))");
        MarkdownTextFragment click = fragmentContaining(fragments, "first");
        MarkdownTextFragment hover = fragmentContaining(fragments, "second");
        MarkdownTextFragment emptyId = fragmentContaining(fragments, "third");

        assertEquals("open_settings", click.clickEvent.identifier);
        assertEquals(List.of(click), click.clickEvent.eventFragments);
        assertNull(click.hyperlink);
        assertEquals("tip", hover.hoverEvent.identifier);
        assertEquals(List.of(hover), hover.hoverEvent.eventFragments);
        assertNull(hover.hyperlink);
        assertNull(emptyId.clickEvent);
        assertEquals("click:", emptyId.hyperlink.link);
        assertEquals("event(1)", fragmentContaining(fragments, "fourth").clickEvent.identifier);
        assertEquals("first second third fourth", joinText(fragments));
    }

    @Test
    void escapedBracketsAreTextOfTheLabel() {
        // [a\]b \[c](target) d
        List<MarkdownTextFragment> fragments = parse("[a\\]b \\[c](target) d");
        MarkdownTextFragment first = fragmentContaining(fragments, "a]b");

        assertNotNull(first.hyperlink);
        assertSame(first.hyperlink, fragmentContaining(fragments, "[c").hyperlink);
        assertEquals("target", first.hyperlink.link);
        assertNull(fragmentContaining(fragments, "d").hyperlink);
        assertEquals("a]b [c d", joinText(fragments));
    }

    @Test
    void labelWithOnlyAnEscapedClosingBracketIsNoLink() {
        // [a\](x) and [b](a longer target) c
        List<MarkdownTextFragment> fragments = parse("[a\\](x) and [b](a longer target) c");
        MarkdownTextFragment link = fragmentContaining(fragments, "b");

        assertEquals("a longer target", link.hyperlink.link);
        assertEquals(List.of(link), link.hyperlink.hyperlinkFragments);
        for (MarkdownTextFragment fragment : fragments) {
            if (fragment != link) assertNull(fragment.hyperlink);
        }
        assertEquals("[a](x) and b c", joinText(fragments));
    }

    @Test
    void escapedBackslashInFrontOfTheClosingBracketLeavesItActive() {
        // [a\\](target) b
        List<MarkdownTextFragment> fragments = parse("[a\\\\](target) b");
        MarkdownTextFragment link = fragmentContaining(fragments, "a");

        assertEquals("a\\ ", link.text);
        assertEquals("target", link.hyperlink.link);
        assertNull(fragmentContaining(fragments, "b").hyperlink);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[a\\]](click:event) b", "[a\\]](hover:event) b"})
    void textEventsEndAtTheSameBracketAsHyperlinks(String text) {
        // [a\]](click:event) b
        List<MarkdownTextFragment> fragments = parse(text);
        MarkdownTextFragment event = fragmentContaining(fragments, "a]");

        assertEquals("event", (event.clickEvent != null) ? event.clickEvent.identifier : event.hoverEvent.identifier);
        assertNull(fragmentContaining(fragments, "b").clickEvent);
        assertNull(fragmentContaining(fragments, "b").hoverEvent);
        assertEquals("a] b", joinText(fragments));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.invalid/wiki/Name_(disambiguation)", "a(b)c", "(a)", "a((b)(c))d", "()"})
    void linkTargetCanHoldPairsOfRoundBrackets(String target) {
        List<MarkdownTextFragment> fragments = parse("see [the link](" + target + ") and more");
        MarkdownTextFragment link = fragmentContaining(fragments, "link");

        assertEquals(target, link.hyperlink.link);
        assertSame(link.hyperlink, fragmentContaining(fragments, "the").hyperlink);
        assertNull(fragmentContaining(fragments, "see").hyperlink);
        assertNull(fragmentContaining(fragments, "more").hyperlink);
        assertEquals("see the link and more", joinText(fragments));
    }

    @Test
    void linkTargetEndsAtTheFirstClosingBracketWithoutAnOpeningOne() {
        List<MarkdownTextFragment> fragments = parse("[label](a(b)c)d) rest");

        assertEquals("a(b)c", fragmentContaining(fragments, "label").hyperlink.link);
        assertEquals("labeld) rest", joinText(fragments));
    }

    @Test
    void codeInsideALabelKeepsTheLink() {
        // [label `code` more](target) rest and [a `\]` b](target) c
        List<MarkdownTextFragment> fragments = parse("[label `code` more](target) rest");
        List<MarkdownTextFragment> escaped = parse("[a `\\]` b](target) c");
        MarkdownTextFragment code = fragmentContaining(fragments, "code");
        MarkdownTextFragment escapedCode = fragmentContaining(escaped, "\\]");

        assertNotNull(code.codeBlockContext);
        assertEquals("target", code.hyperlink.link);
        assertSame(code.hyperlink, fragmentContaining(fragments, "more").hyperlink);
        assertNull(fragmentContaining(fragments, "rest").hyperlink);
        // An escaped bracket inside code of a label stays with its backslash
        assertNotNull(escapedCode.codeBlockContext);
        assertEquals("target", escapedCode.hyperlink.link);
        assertSame(escapedCode.hyperlink, fragmentContaining(escaped, "b").hyperlink);
        assertNull(fragmentContaining(escaped, "c").hyperlink);
        assertEquals("a \\] b c", joinText(escaped));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[label `code](target) more` rest", "[label ;;plain](target) more;; rest", "[label `code](click:event) more` rest", "[label ;;plain](hover:event) more;; rest"})
    void endOfALabelInsideCodeOrPlainTextIsTextAndEndsNoLink(String text) {
        List<MarkdownTextFragment> fragments = parse(text);

        for (MarkdownTextFragment fragment : fragments) {
            assertNull(fragment.hyperlink);
            assertNull(fragment.clickEvent);
            assertNull(fragment.hoverEvent);
        }
        // Only the markers of the code or plain text are gone
        assertEquals(text.replace("`", "").replace(";;", ""), joinText(fragments));
        assertTrue(isLiteral(fragmentContaining(fragments, "](")));
        assertTrue(isLiteral(fragmentContaining(fragments, "more")));
        assertFalse(isLiteral(fragmentContaining(fragments, "rest")));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[label `code](inner) more` rest](target) behind", "[label ;;plain](inner) more;; rest](target) behind"})
    void labelEndsBehindCodeOrPlainTextThatHoldsABracket(String text) {
        List<MarkdownTextFragment> fragments = parse(text);
        MarkdownTextFragment link = fragmentContaining(fragments, "label");

        assertEquals("target", link.hyperlink.link);
        assertSame(link.hyperlink, fragmentContaining(fragments, "](inner)").hyperlink);
        assertSame(link.hyperlink, fragmentContaining(fragments, "rest").hyperlink);
        assertNull(fragmentContaining(fragments, "behind").hyperlink);
        assertEquals(text.replace("`", "").replace(";;", "").replace("[", "").replace("](target)", ""), joinText(fragments));
    }

    @Test
    void labelDoesNotEndInAnotherLineBehindPlainTextThatHoldsABracket() {
        List<MarkdownTextFragment> fragments = parse("[label ;;plain](inner)\nmore;; rest](target) behind");

        assertTrue(fragments.stream().allMatch(fragment -> fragment.hyperlink == null));
        assertEquals("[label plain](inner)more rest](target) behind", joinText(fragments));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.invalid", "click:event", "hover:event"})
    void spaceBehindALinkJoinsItsLastFragmentAndEndsItsWord(String target) {
        List<MarkdownTextFragment> fragments = parse("[two words](" + target + ") next");
        MarkdownTextFragment last = fragmentContaining(fragments, "words");

        assertEquals("words ", last.text);
        assertTrue(last.endOfWord);
        assertEquals("next", fragments.get(fragments.indexOf(last) + 1).text);
    }

    @ParameterizedTest
    @ValueSource(strings = {"next", ".", ")", "**bold**"})
    void textDirectlyBehindALinkStaysInItsWord(String textBehindLink) {
        MarkdownTextFragment link = fragmentContaining(parse("[link](https://example.invalid)" + textBehindLink), "link");

        assertEquals("link", link.text);
        assertFalse(link.endOfWord);
        // Text in front of a link only ends its word with a space
        assertFalse(fragmentContaining(parse("word[link](https://example.invalid)"), "word").endOfWord);
        assertTrue(fragmentContaining(parse("word [link](https://example.invalid)"), "word").endOfWord);
    }

    @ParameterizedTest
    @ValueSource(strings = {"[link](https://example.invalid)\nnext", "[link](https://example.invalid)"})
    void lineEndBehindALinkGetsAFragmentOfItsOwn(String text) {
        List<MarkdownTextFragment> fragments = parse(text);
        MarkdownTextFragment link = fragmentContaining(fragments, "link");
        MarkdownTextFragment lineEnd = fragments.get(fragments.indexOf(link) + 1);

        assertFalse(link.endOfWord);
        assertFalse(link.naturalLineBreakAfter);
        assertEquals("", lineEnd.text);
        assertTrue(lineEnd.naturalLineBreakAfter);
    }

    @ParameterizedTest
    @ValueSource(strings = {"alt", "Logo (dark)", "a) b", "(c", ""})
    void imageLineBecomesOneImageFragmentWithItsAlternativeText(String label) {
        List<MarkdownTextFragment> image = parse("![" + label + "](image(1).png)\ntext");
        List<MarkdownTextFragment> linkedImage = parse("[![" + label + "](logo.png)](https://example.invalid/(page))\ntext");

        assertEquals(2, image.size());
        assertEquals("image(1).png", image.get(0).imageSupplier.getSourceWithoutPrefix());
        assertEquals(label, image.get(0).imageAltText);
        assertNull(image.get(0).hyperlink);
        assertTrue(image.get(0).naturalLineBreakAfter);
        assertNull(image.get(1).imageSupplier);
        assertNull(image.get(1).imageAltText);
        assertEquals(2, linkedImage.size());
        assertEquals("logo.png", linkedImage.get(0).imageSupplier.getSourceWithoutPrefix());
        assertEquals(label, linkedImage.get(0).imageAltText);
        assertEquals("https://example.invalid/(page)", linkedImage.get(0).hyperlink.link);
        assertEquals(List.of(linkedImage.get(0)), linkedImage.get(0).hyperlink.hyperlinkFragments);
        assertNull(linkedImage.get(1).imageSupplier);
        assertNull(linkedImage.get(1).hyperlink);
    }

    @Test
    void alternativeTextComesWithoutTheBackslashesOfItsEscapes() {
        // ![a\]b \*c\\ \d](image.png)
        List<MarkdownTextFragment> image = parse("![a\\]b \\*c\\\\ \\d](image.png)");
        assertEquals(1, image.size());
        assertEquals("image.png", image.get(0).imageSupplier.getSourceWithoutPrefix());
        assertEquals("a]b *c\\ \\d", image.get(0).imageAltText);
        // [![\[a\]](image.png)](https://example.invalid)
        assertEquals("[a]", parse("[![\\[a\\]](image.png)](https://example.invalid)").get(0).imageAltText);
    }

    @ParameterizedTest
    @ValueSource(strings = {"![alt](image.png", "![al[t](image.png)", "![alt](ima(ge.png)", "[![alt](image.png)]", "[![alt](image.png)](target"})
    void invalidImageLinesCreateNoImageFragment(String text) {
        for (MarkdownTextFragment fragment : parse(text)) assertNull(fragment.imageSupplier);
    }

    @Test
    void imageOnlyStartsALineOrATableCell() {
        List<MarkdownTextFragment> fragments = parse("text ![inline](image.png) [link](https://example.invalid)\n| ![cell](image.png) |\n| --- |");

        for (MarkdownTextFragment fragment : fragments) assertNull(fragment.imageAltText);
        // The content of a table cell starts a line
        MarkdownTextFragment cellImage = tableFragment(fragments, 0).tableContext.rows.get(0).cells.get(0).fragments.get(0);
        assertNotNull(cellImage.imageSupplier);
        assertEquals("cell", cellImage.imageAltText);
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://example.invalid", "click:some_event", "hover:some_event"})
    void hoveringOneFragmentUnderlinesAllFragmentsOfItsLink(String target) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("plain [first second](" + target + ") after", 400);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");
        MarkdownTextFragment plain = renderer.fragmentContaining("plain");
        Component firstComponent = first.getRenderComponent();
        Component plainComponent = plain.getRenderComponent();
        assertFalse(firstComponent.getStyle().isUnderlined());
        assertNull(MarkdownLinkPainter.getUnderlineColor(first));

        second.setHovered(true);

        // The underline of the classic look is part of the text, so the font draws it
        Component hoveredComponent = first.getRenderComponent();
        assertNotSame(firstComponent, hoveredComponent);
        assertTrue(hoveredComponent.getStyle().isUnderlined());
        assertTrue(second.getRenderComponent().getStyle().isUnderlined());
        assertNull(MarkdownLinkPainter.getUnderlineColor(first));
        assertSame(hoveredComponent, first.getRenderComponent());
        assertSame(plainComponent, plain.getRenderComponent());

        second.setHovered(false);

        assertFalse(first.getRenderComponent().getStyle().isUnderlined());
        assertFalse(second.getRenderComponent().getStyle().isUnderlined());
    }

    @Test
    void linkStaysHoveredWhileAnyOfItsFragmentsIs() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("[first second](https://example.invalid)", 400);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");

        first.setHovered(true);
        first.setHovered(true);
        second.setHovered(true);
        first.setHovered(false);

        assertTrue(first.hyperlink.isHovered());
        assertTrue(first.getRenderComponent().getStyle().isUnderlined());

        second.setHovered(false);

        assertFalse(first.hyperlink.isHovered());
        assertFalse(first.getRenderComponent().getStyle().isUnderlined());
    }

    @Test
    void underlineModeDecidesWhenLinksAreUnderlined() {
        MarkdownTestRenderer renderer = pixelRenderer("[link](https://example.invalid)");
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");

        renderer.getStyle().linkUnderline.set(MarkdownUnderlineMode.NEVER);
        assertNull(MarkdownLinkPainter.getUnderlineColor(link));
        link.setHovered(true);
        assertNull(MarkdownLinkPainter.getUnderlineColor(link));
        link.setHovered(false);

        renderer.getStyle().linkUnderline.set(MarkdownUnderlineMode.ON_HOVER);
        assertNull(MarkdownLinkPainter.getUnderlineColor(link));
        link.setHovered(true);
        assertSame(renderer.getStyle().linkHoverUnderlineColor, MarkdownLinkPainter.getUnderlineColor(link));

        // Without a hover color of its own, the underline keeps its color under the mouse
        renderer.getStyle().linkHoverUnderlineColor.set(null);
        assertSame(renderer.getStyle().linkUnderlineColor, MarkdownLinkPainter.getUnderlineColor(link));

        // Without any color of its own, the underline is part of the text again
        renderer.getStyle().linkUnderlineColor.set(null);
        assertNull(MarkdownLinkPainter.getUnderlineColor(link));
        assertTrue(link.getRenderComponent().getStyle().isUnderlined());
        renderer.getStyle().linkUnderline.set(MarkdownUnderlineMode.NEVER);
        assertFalse(link.getRenderComponent().getStyle().isUnderlined());
    }

    @Test
    void underlineEndsWhereTheTextOfTheLinkEnds() {
        MarkdownTestRenderer renderer = pixelRenderer("a [first second](https://example.invalid) b");
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");
        assertEquals("first ", first.text);
        assertEquals("second ", second.text);

        // The Minecraft font ends every letter with an empty column, which is no part of the underline. The space between the words of a link is.
        assertEquals((6 * CHAR_WIDTH) - 1, MarkdownLinkPainter.getUnderlineWidth(first));
        assertEquals((6 * CHAR_WIDTH) - 1, MarkdownLinkPainter.getUnderlineWidth(second));

        renderer.getStyle().trimGlyphSpacing.set(false);
        renderer.setTextBaseScale(2.0F);
        renderer.tick();

        assertEquals(6 * CHAR_WIDTH * 2, MarkdownLinkPainter.getUnderlineWidth(renderer.fragmentContaining("second")));
    }

    @Test
    void underlineEndsBehindTheLastLetterOfALineTheLinkWrapsAt() {
        // The line has room for "a first" and the space behind it, but not for the second word of the link
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("a [first second](https://example.invalid) b", 80);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        renderer.setAutoLineBreakingEnabled(true);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        MarkdownTextFragment second = renderer.fragmentContaining("second");

        assertTrue(first.autoLineBreakAfter);
        assertNotSame(first.parentLine, second.parentLine);
        assertEquals((5 * CHAR_WIDTH) - 1, MarkdownLinkPainter.getUnderlineWidth(first));
        assertEquals((6 * CHAR_WIDTH) - 1, MarkdownLinkPainter.getUnderlineWidth(second));
    }

    @Test
    void linkColorsAndTheOptionalHoverColorRebuildTheComponent() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("[link](https://example.invalid) [click](click:id) [hover](hover:id)", 400);
        renderer.tick();
        MarkdownTextFragment link = renderer.fragmentContaining("link");
        MarkdownTextFragment click = renderer.fragmentContaining("click");
        MarkdownTextFragment hover = renderer.fragmentContaining("hover");
        Component linkComponent = link.getRenderComponent();
        Component clickComponent = click.getRenderComponent();
        Component hoverComponent = hover.getRenderComponent();

        renderer.setHyperlinkColor(DrawableColor.of(1, 2, 3));
        renderer.setTextClickEventColor(DrawableColor.of(4, 5, 6));
        renderer.setTextHoverEventColor(DrawableColor.of(7, 8, 9));
        renderer.getStyle().linkHoverColor.set(DrawableColor.of(10, 11, 12));

        assertNotSame(linkComponent, link.getRenderComponent());
        assertNotSame(clickComponent, click.getRenderComponent());
        assertNotSame(hoverComponent, hover.getRenderComponent());
        assertEquals(0x010203, rgb(link.getRenderComponent()));
        assertEquals(0x040506, rgb(click.getRenderComponent()));
        assertEquals(0x070809, rgb(hover.getRenderComponent()));
        link.setHovered(true);
        assertEquals(0x0A0B0C, rgb(link.getRenderComponent()));
    }

    @Test
    void lineEndRemovesTheTrailingSpaceOfLinks() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("[first second](https://example.invalid) after", 2000);
        renderer.tick();
        MarkdownTextFragment first = renderer.fragmentContaining("first");
        assertTrue(first.text.endsWith(" "));
        assertEquals(first.text, first.getRenderComponent().getString());

        // Wraps the line right after the first word of the link
        renderer.setOptimalWidth(first.getRenderWidth() + 6);
        renderer.tick();

        assertTrue(first.autoLineBreakAfter);
        assertEquals("first", first.getRenderComponent().getString());

        renderer.setOptimalWidth(2000);
        renderer.tick();

        assertFalse(first.autoLineBreakAfter);
        assertEquals(first.text, first.getRenderComponent().getString());
    }

    @Test
    void lastFragmentOfALinkKeepsItsTrailingSpaceOutOfTheLinkStyle() {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer("[first second](https://example.invalid) after", 2000);
        renderer.tick();
        MarkdownTextFragment second = renderer.fragmentContaining("second");
        assertTrue(second.text.endsWith(" "));
        second.setHovered(true);

        Component component = second.getRenderComponent();

        assertEquals("second ", component.getString());
        assertTrue(component.getStyle().isUnderlined());
        assertEquals(1, component.getSiblings().size());
        assertEquals(" ", component.getSiblings().get(0).getString());
        assertFalse(component.getSiblings().get(0).getStyle().isUnderlined());
    }

    @Test
    void imageSmallerThanTheTextKeepsItsSize() {
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, new TestImage(100, 50));
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");

        assertEquals(100, fragment.getRenderWidth());
        assertEquals(50, fragment.getRenderHeight());
        assertEquals(50, fragment.parentLine.getLineHeight());
        assertRealHeightMatchesLines(renderer);
    }

    @Test
    void imageWiderThanTheTextShrinksToTheWidthOfTheText() {
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, new TestImage(600, 300));
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");

        assertEquals(196, fragment.getRenderWidth());
        assertEquals(98, fragment.getRenderHeight());
        assertEquals(200, renderer.getRealWidth());
        assertRealHeightMatchesLines(renderer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"IMAGE\n" + "WIDE", "WIDE\n" + "IMAGE"})
    void imageNextToALineThatIsWiderThanTheOptimalWidthGetsAsWideAsThatLine(String text) {
        MarkdownTestRenderer renderer = rendererWithImage(text.replace("WIDE", WIDE_WORD), 200, new TestImage(600, 300));
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
        float textWidth = WIDE_WORD.length() * CHAR_WIDTH;

        assertEquals(textWidth + 4, renderer.getRealWidth());
        assertEquals(textWidth, fragment.getRenderWidth());
        assertEquals(textWidth / 2, fragment.getRenderHeight());
        assertEquals(textWidth / 2, fragment.parentLine.getLineHeight());
        assertRealHeightMatchesLines(renderer);
    }

    @Test
    void imageGetsItsSizeWhenItsTextureFinishesLoading() {
        TestImage image = new TestImage(0, 0);
        image.texture = null;
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, image);
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
        float textLineOffset = renderer.fragmentContaining("text").parentLine.offsetY;
        assertEquals(10, fragment.parentLine.getLineHeight());
        int layouts = renderer.layouts;

        image.texture = new TestTexture(100, 50);
        renderer.tick();

        assertEquals(50, fragment.parentLine.getLineHeight());
        assertEquals(100, fragment.parentLine.getLineWidth());
        assertEquals(textLineOffset + 40, renderer.fragmentContaining("text").parentLine.offsetY);
        assertEquals(renderer.getY() + textLineOffset + 40, renderer.fragmentContaining("text").y);
        assertRealHeightMatchesLines(renderer);
        // Lines wrap the same with every image size, so the lines only get measured and positioned again
        assertEquals(layouts, renderer.layouts);
    }

    /**
     * Textures load on another thread, so the size of an image can arrive at any moment, also while the layout measures the line of the image.
     * The texture of this test gets its size at a different one of the looks the layout takes at it in every round.
     *
     * @param readsBetweenValues How many looks at the texture lie between the arrival of its width, its height and its aspect ratio. They arrive together with 0.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6})
    void imageThatFinishesLoadingWhileItsLineGetsMeasuredStillGetsItsSize(int readsBetweenValues) {
        for (int loadsAtRead = 1; loadsAtRead <= 60; loadsAtRead++) {
            String round = "loads at read " + loadsAtRead;
            TestImage image = new TestImage(0, 0);
            LoadingTexture texture = new LoadingTexture(100, 50, readsBetweenValues);
            image.texture = texture;
            MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, image);
            MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
            float textLineOffset = renderer.fragmentContaining("text").parentLine.offsetY;
            assertEquals(10, fragment.parentLine.getLineHeight(), round);

            texture.readsUntilLoading = loadsAtRead;
            // The layout measures all lines again, and looks at the image once per frame after that
            renderer.setOptimalWidth(201);
            for (int frame = 0; !texture.isLoaded(); frame++) {
                assertTrue(frame < 100, round);
                renderer.tick();
            }
            renderer.tick();

            assertEquals(50, fragment.parentLine.getLineHeight(), round);
            assertEquals(100, fragment.parentLine.getLineWidth(), round);
            assertEquals(textLineOffset + 40, renderer.fragmentContaining("text").parentLine.offsetY, round);
        }
    }

    @Test
    void imageGetsMeasuredAgainOnlyWhenTheSizeOfItsTextureChanges() {
        TestImage image = new TestImage(100, 50);
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, image);
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
        float realHeight = renderer.getRealHeight();

        // The next measurement would show this, so the size staying the same proves that nothing measured the line again
        fragment.parentLine.lineHeight = 1234;
        renderer.tick();
        renderer.getRealHeight();
        assertEquals(1234, fragment.parentLine.getLineHeight());

        ((TestTexture) image.texture).height = 80;
        renderer.tick();

        assertEquals(80, fragment.parentLine.getLineHeight());
        assertEquals(realHeight + 30, renderer.getRealHeight());
    }

    @Test
    void wholeMultipleNeverGoesAboveTheMaximumFactorOrBelowOne() {
        assertEquals(2, MarkdownImagePainter.getWholeMultiple(96, 226, 3));
        assertEquals(3, MarkdownImagePainter.getWholeMultiple(96, 288, 3));
        assertEquals(3, MarkdownImagePainter.getWholeMultiple(96, 5000, 3));
        assertEquals(2, MarkdownImagePainter.getWholeMultiple(96, 287.9F, 3));
        assertEquals(1, MarkdownImagePainter.getWholeMultiple(96, 50, 3));
        assertEquals(1, MarkdownImagePainter.getWholeMultiple(96, 5000, 1));
        assertEquals(2, MarkdownImagePainter.getWholeMultiple(96, 5000, 2.9F));
        assertEquals(1, MarkdownImagePainter.getWholeMultiple(96, 5000, 0));
        assertEquals(1, MarkdownImagePainter.getWholeMultiple(0, 5000, 3));
    }

    @Test
    void wholeMultipleScalingEnlargesImagesByTheBiggestFactorThatFitsTheTextArea() {
        MarkdownTestRenderer renderer = pixelRendererWithImage("IMAGE\ntext", 238, new TestImage(96, 44), "The Glowmoss Caves");
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
        float frame = fragment.getRenderWidth() - MarkdownImagePainter.getImageWidth(fragment);

        // The text area is 230 pixels wide, so the image with its frame fits twice but not three times
        assertEquals(192, MarkdownImagePainter.getImageWidth(fragment));
        assertEquals(88, MarkdownImagePainter.getImageHeight(fragment));
        assertEquals(MarkdownRenderer.MarkdownLineAlignment.CENTERED, fragment.parentLine.alignment);
        assertEquals(4 + ((230 - fragment.getRenderWidth()) / 2), fragment.parentLine.offsetX);
        assertTrue(frame > 0);

        // An image that is too wide for a whole factor shrinks to the text area
        TestImage wide = new TestImage(600, 300);
        fragment.imageSupplier = wide;
        renderer.setOptimalWidth(239);
        renderer.setOptimalWidth(238);
        renderer.tick();

        assertEquals(230 - frame, MarkdownImagePainter.getImageWidth(fragment));
        assertEquals(230, fragment.getRenderWidth());
        assertEquals(238, renderer.getRealWidth());
    }

    @Test
    void captionWrapsInsideTheTextAreaAndOnlyShowsIfTheStyleSaysSoAndTheImageHasAnAlternativeText() {
        String words = "one two three four five six seven eight nine ten eleven twelve thirteen fourteen";
        MarkdownTestRenderer renderer = pixelRendererWithImage("IMAGE\ntext", 238, new TestImage(96, 44), words);
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");
        MarkdownImagePainter.Caption caption = fragment.imageCaption;
        float height = fragment.getRenderHeight();

        assertTrue(caption.lines.length > 1);
        StringBuilder captionWords = new StringBuilder();
        for (int i = 0; i < caption.lines.length; i++) {
            assertTrue(caption.widths[i] <= 230, "caption line is wider than the text area");
            assertEquals(caption.lines[i].getString().length() * CHAR_WIDTH, caption.widths[i]);
            captionWords.append((i > 0) ? " " : "").append(caption.lines[i].getString());
        }
        assertEquals(words, captionWords.toString());
        assertRealHeightCoversLastLine(renderer);

        renderer.getStyle().imageCaption.set(false);
        renderer.tick();

        assertNull(fragment.imageCaption);
        // Lines of the caption are a line spacing apart
        assertEquals(renderer.getStyle().imageCaptionGap.get() + (caption.lines.length * 9) + ((caption.lines.length - 1) * renderer.getLineSpacing()), height - fragment.getRenderHeight());

        renderer.getStyle().imageCaption.set(true);
        fragment.imageAltText = "   ";
        renderer.setOptimalWidth(239);
        renderer.tick();
        assertNull(fragment.imageCaption);
    }

    @Test
    void imageAlignmentOfTheStyleOverridesTheAlignmentOfTheText() {
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, new TestImage(100, 50));
        assertEquals(2, renderer.fragmentContaining("IMAGE").parentLine.offsetX);

        renderer.getStyle().imageAlignment.set(MarkdownImageAlignment.RIGHT);
        renderer.tick();
        assertEquals(2 + 196 - 100, renderer.fragmentContaining("IMAGE").parentLine.offsetX);

        renderer.getStyle().imageAlignment.set(MarkdownImageAlignment.CENTER);
        renderer.tick();
        assertEquals(2 + 48, renderer.fragmentContaining("IMAGE").parentLine.offsetX);
    }

    @Test
    void frameAddsToTheSizeOfAnImageAtItsOwnSize() {
        MarkdownTestRenderer renderer = rendererWithImage("IMAGE\ntext", 200, new TestImage(100, 50));
        renderer.getStyle().imageFrameWidth.set(1.5F);
        renderer.tick();
        MarkdownTextFragment fragment = renderer.fragmentContaining("IMAGE");

        assertEquals(100, MarkdownImagePainter.getImageWidth(fragment));
        assertEquals(100 + 6, fragment.getRenderWidth());
        assertEquals(50 + 6, fragment.getRenderHeight());
    }

    private static boolean isLiteral(MarkdownTextFragment fragment) {
        return fragment.plainText || (fragment.codeBlockContext != null);
    }

    private static MarkdownTestRenderer pixelRenderer(String text) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, 400);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        return renderer;
    }

    private static MarkdownTestRenderer rendererWithImage(String text, float optimalWidth, TestImage image) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, optimalWidth);
        return withImage(renderer, optimalWidth, image, null);
    }

    private static MarkdownTestRenderer pixelRendererWithImage(String text, float optimalWidth, TestImage image, @Nullable String altText) {
        MarkdownTestRenderer renderer = new MarkdownTestRenderer(text, optimalWidth);
        renderer.setParentRenderScale(3.0F);
        renderer.getStyle().applyLook(MarkdownLook.PIXEL);
        return withImage(renderer, optimalWidth, image, altText);
    }

    /**
     * Images load through the game's resource system, so the test turns the text fragment "IMAGE" into an image fragment and lays the text out again.
     */
    private static MarkdownTestRenderer withImage(MarkdownTestRenderer renderer, float optimalWidth, TestImage image, @Nullable String altText) {
        renderer.tick();
        renderer.fragmentContaining("IMAGE").imageSupplier = image;
        renderer.fragmentContaining("IMAGE").imageAltText = altText;
        renderer.setOptimalWidth(optimalWidth + 1);
        renderer.tick();
        renderer.setOptimalWidth(optimalWidth);
        renderer.tick();
        return renderer;
    }

    private static void assertRealHeightCoversLastLine(MarkdownTestRenderer renderer) {
        MarkdownTextLine lastLine = renderer.lines.get(renderer.lines.size() - 1);
        assertEquals(lastLine.offsetY + lastLine.getLineHeight() + 4, renderer.getRealHeight());
    }

    private static void assertRealHeightMatchesLines(MarkdownTestRenderer renderer) {
        float height = 0;
        for (MarkdownTextLine line : renderer.lines) {
            float lineHeight = 0;
            for (MarkdownTextFragment fragment : line.fragments) lineHeight = Math.max(lineHeight, fragment.getRenderHeight());
            assertEquals(line.paddingTop + lineHeight + line.paddingBottom, line.getLineHeight());
            height += lineHeight + renderer.getLineSpacing();
        }
        assertEquals(height + (renderer.getBorder() * 2), renderer.getRealHeight());
        MarkdownTextLine lastLine = renderer.lines.get(renderer.lines.size() - 1);
        assertTrue((lastLine.offsetY + lastLine.getLineHeight()) <= renderer.getRealHeight());
    }

    private static final class TestImage extends ResourceSupplier<ITexture> {

        @Nullable
        private ITexture texture;

        private TestImage(int width, int height) {
            super(ITexture.class, FileMediaType.IMAGE, "test");
            this.texture = new TestTexture(width, height);
        }

        @Override
        public @Nullable ITexture get() {
            return this.texture;
        }

    }

    /**
     * A texture that loads the way the textures of the game do: it has the size of a placeholder until its width, its height and
     * its aspect ratio arrive one after the other. Another thread sets them there, which can happen between any two looks at the texture.
     */
    private static final class LoadingTexture extends TestTexture {

        private final int loadedWidth;
        private final int loadedHeight;
        private final int readsBetweenValues;
        private AspectRatio aspectRatio = new AspectRatio(10, 10);
        /** How many looks at the texture are left until its width arrives. It does not load while this is 0. */
        private int readsUntilLoading = 0;
        private int valuesToArrive = 3;
        private int readsUntilNextValue = 0;

        private LoadingTexture(int loadedWidth, int loadedHeight, int readsBetweenValues) {
            super(10, 10);
            this.loadedWidth = loadedWidth;
            this.loadedHeight = loadedHeight;
            this.readsBetweenValues = readsBetweenValues;
        }

        private boolean isLoaded() {
            return this.valuesToArrive == 0;
        }

        private void onRead() {
            if ((this.readsUntilLoading > 0) && (--this.readsUntilLoading == 0)) this.readsUntilNextValue = 1;
            if ((this.readsUntilNextValue == 0) || (--this.readsUntilNextValue > 0)) return;
            do {
                if (this.valuesToArrive == 3) this.width = this.loadedWidth;
                if (this.valuesToArrive == 2) this.height = this.loadedHeight;
                if (this.valuesToArrive == 1) this.aspectRatio = new AspectRatio(this.loadedWidth, this.loadedHeight);
                this.valuesToArrive--;
            } while ((this.valuesToArrive > 0) && (this.readsBetweenValues == 0));
            if (this.valuesToArrive > 0) this.readsUntilNextValue = this.readsBetweenValues;
        }

        @Override
        public int getWidth() {
            this.onRead();
            return super.getWidth();
        }

        @Override
        public int getHeight() {
            this.onRead();
            return super.getHeight();
        }

        @Override
        public @NotNull AspectRatio getAspectRatio() {
            this.onRead();
            return this.aspectRatio;
        }

    }

    private static class TestTexture implements ITexture {

        protected int width;
        protected int height;

        private TestTexture(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public @Nullable ResourceLocation getResourceLocation() {
            return null;
        }

        @Override
        public int getWidth() {
            return this.width;
        }

        @Override
        public int getHeight() {
            return this.height;
        }

        @Override
        public @NotNull AspectRatio getAspectRatio() {
            return new AspectRatio(this.width, this.height);
        }

        @Override
        public void reset() {
        }

        @Override
        public @Nullable InputStream open() {
            return null;
        }

        @Override
        public boolean isReady() {
            return true;
        }

        @Override
        public boolean isLoadingCompleted() {
            return true;
        }

        @Override
        public boolean isLoadingFailed() {
            return false;
        }

        @Override
        public boolean isClosed() {
            return false;
        }

        @Override
        public void close() {
        }

    }

}
