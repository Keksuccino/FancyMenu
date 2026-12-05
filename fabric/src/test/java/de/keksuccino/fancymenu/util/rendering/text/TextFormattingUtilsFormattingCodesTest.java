package de.keksuccino.fancymenu.util.rendering.text;

import org.junit.jupiter.api.Test;

import java.lang.management.ManagementFactory;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class TextFormattingUtilsFormattingCodesTest {

    private static final String ALL_CODES = "0123456789abcdeflmnokr";
    // Codes, their uppercase forms, characters right next to the code ranges, prefixes, escapes and characters outside of Latin-1
    private static final char[] INPUT_CHARACTERS = "&§&§0159acfklmnor0AFKLR/:`ghjpqsxz %\\\"{}\nä中😀".toCharArray();

    @Test
    void convertsEveryLowercaseCode() {
        StringBuilder in = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (char code : ALL_CODES.toCharArray()) {
            in.append('&').append(code).append(' ');
            expected.append('§').append(code).append(' ');
        }
        assertEquals(expected.toString(), TextFormattingUtils.replaceFormattingCodes(in.toString(), "&", "§"));
        assertEquals(in.toString(), TextFormattingUtils.replaceFormattingCodes(expected.toString(), "§", "&"));
    }

    @Test
    void keepsEverythingThatIsNoLowercaseCode() {
        assertEquals("&A&F&K&L&R&g&j&p&q&s&x&z& &/&:&`", TextFormattingUtils.replaceFormattingCodes("&A&F&K&L&R&g&j&p&q&s&x&z& &/&:&`", "&", "§"));
        assertEquals("abc&", TextFormattingUtils.replaceFormattingCodes("abc&", "&", "§"));
        assertEquals("&", TextFormattingUtils.replaceFormattingCodes("&", "&", "§"));
        assertEquals("", TextFormattingUtils.replaceFormattingCodes("", "&", "§"));
    }

    @Test
    void handlesPrefixesNextToEachOther() {
        assertEquals("&§a", TextFormattingUtils.replaceFormattingCodes("&&a", "&", "§"));
        assertEquals("§a§b&", TextFormattingUtils.replaceFormattingCodes("&a&b&", "&", "§"));
        assertEquals("&§a", TextFormattingUtils.replaceFormattingCodes("&&&a", "&&", "§"));
        assertEquals("a&b", TextFormattingUtils.replaceFormattingCodes("&a&&b", "&", ""));
        assertEquals("§a§1x", TextFormattingUtils.replaceFormattingCodes("a1x", "", "§"));
    }

    @Test
    void prefixesWithCodeCharactersGetConvertedOneCodeAfterTheOther() {
        // The codes get converted in the order 0-9, a-f, l, m, n, o, k, r, so a converted code can form the prefix of the next one
        assertEquals("§a§0", TextFormattingUtils.replaceFormattingCodes("aaa0", "a", "§"));
        assertEquals("&r&r", TextFormattingUtils.replaceFormattingCodes("&r&rr", "&r", "&"));
        assertEquals("x00xa", TextFormattingUtils.replaceFormattingCodes("x0x0a", "x0", "0x"));
        assertEquals("rkk", TextFormattingUtils.replaceFormattingCodes("rrk", "r", "k"));
        assertEquals("&0&0a", TextFormattingUtils.replaceFormattingCodes("0&0&a", "0&", "&0"));
    }

    @Test
    void returnsTheTextItselfWhenNothingGetsConverted() {
        String[] inputs = {"Singleplayer", "&A&x &", "", "§a", "&&&"};
        for (String input : inputs) assertSame(input, TextFormattingUtils.replaceFormattingCodes(input, "&", "§"));
        String plain = "no codes here";
        assertSame(plain, TextFormattingUtils.replaceFormattingCodes(plain, "aa", "x"));
    }

    @Test
    void convertsLongTextsWithManyCodes() {
        StringBuilder in = new StringBuilder();
        StringBuilder expected = new StringBuilder();
        for (int i = 0; i < 4_000; i++) {
            char code = ALL_CODES.charAt(i % ALL_CODES.length());
            in.append("&&").append(code).append("&Z text ");
            expected.append("&§").append(code).append("&Z text ");
        }
        assertEquals(expected.toString(), TextFormattingUtils.replaceFormattingCodes(in.toString(), "&", "§"));
    }

    @Test
    void textsWithoutCodesGetCheckedWithoutAllocating() {
        assumeTrue(ManagementFactory.getThreadMXBean() instanceof com.sun.management.ThreadMXBean);
        com.sun.management.ThreadMXBean threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        String label = "Singleplayer";
        String longText = "word & word &Z ".repeat(1_000);
        // The first calls load all classes, which keeps their one-time allocations out of the measured calls
        TextFormattingUtils.replaceFormattingCodes(label, "&", "§");
        TextFormattingUtils.replaceFormattingCodes(longText, "&", "§");

        int calls = 10_000;
        long allocatedBefore = threads.getCurrentThreadAllocatedBytes();
        int checked = 0;
        for (int i = 0; i < calls; i++) {
            checked += TextFormattingUtils.replaceFormattingCodes(label, "&", "§").length();
            checked += TextFormattingUtils.replaceFormattingCodes(longText, "&", "§").length();
        }
        long allocated = threads.getCurrentThreadAllocatedBytes() - allocatedBefore;

        assertEquals(calls * (label.length() + longText.length()), checked);
        // Building the 22 search strings for one call alone takes more than 1 KB
        assertTrue(allocated < 64L * 1024L, () -> "Allocated " + allocated + " bytes for " + (2 * calls) + " calls");
    }

    @Test
    void formattingCodeStartsAtEveryPrefixWithACodeBehindIt() {
        for (char code : ALL_CODES.toCharArray()) {
            assertTrue(TextFormattingUtils.isFormattingCodeAt("&" + code, 0), () -> "&" + code);
            assertTrue(TextFormattingUtils.isFormattingCodeAt("§" + code, 0), () -> "§" + code);
            assertTrue(TextFormattingUtils.isFormattingCodeAt("x§" + code + "x", 1), () -> "§" + code);
            if (Character.isLetter(code)) {
                char uppercase = Character.toUpperCase(code);
                // Minecraft reads the codes behind § case-insensitively, but only lowercase codes behind & get converted
                assertTrue(TextFormattingUtils.isFormattingCodeAt("§" + uppercase, 0), () -> "§" + uppercase);
                assertFalse(TextFormattingUtils.isFormattingCodeAt("&" + uppercase, 0), () -> "&" + uppercase);
            }
        }
    }

    @Test
    void noFormattingCodeStartsAtOtherCharactersOrAtTheEnd() {
        String[] noCodes = {"&g", "§g", "§G", "&&", "§§", "& a", "§ a", "&/", "&:", "&`", "§`", "aa", "a0", "%a"};
        for (String text : noCodes) assertFalse(TextFormattingUtils.isFormattingCodeAt(text, 0), text);
        assertFalse(TextFormattingUtils.isFormattingCodeAt("&", 0));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("a&", 1));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("a§", 1));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("&a", 1));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("&a", 2));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("", 0));
        assertTrue(TextFormattingUtils.isFormattingCodeAt("&&a", 1));
        assertFalse(TextFormattingUtils.isFormattingCodeAt("&&a", 0));
    }

    @Test
    void ampersandCodesAreExactlyTheCodesTheConversionConverts() {
        Random random = new Random(20261120L);
        for (int i = 0; i < 20_000; i++) {
            String text = randomText(random, INPUT_CHARACTERS, 30);
            StringBuilder expected = new StringBuilder(text);
            for (int index = 0; index < text.length(); index++) {
                if ((text.charAt(index) == '&') && TextFormattingUtils.isFormattingCodeAt(text, index)) expected.setCharAt(index, '§');
            }
            assertEquals(expected.toString(), TextFormattingUtils.replaceFormattingCodes(text, "&", "§"), text);
        }
    }

    private static String randomText(Random random, char[] characters, int maximumLength) {
        int length = random.nextInt(maximumLength + 1);
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) text.append(characters[random.nextInt(characters.length)]);
        return text.toString();
    }

}
