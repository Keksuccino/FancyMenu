package de.keksuccino.fancymenu.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

public class MathUtils extends de.keksuccino.konkrete.math.MathUtils {

    /**
     * Clamps the value like Minecraft's former {@code Mth.clamp}.<br>
     * Unlike {@link Math#clamp(long, int, int)}, it never throws: when {@code min} is greater than {@code max}, it returns {@code max}.
     * UI code relies on that, for example for scroll ranges and list indexes that become empty (like {@code clamp(index, 0, size - 1)}).
     */
    public static int clamp(int value, int min, int max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Clamps the value like Minecraft's former {@code Mth.clamp}. When {@code min} is greater than {@code max}, it returns {@code max}.
     */
    public static long clamp(long value, long min, long max) {
        return Math.min(Math.max(value, min), max);
    }

    /**
     * Clamps the value like Minecraft's former {@code Mth.clamp}.<br>
     * When {@code min} is greater than {@code max}, values below {@code min} return {@code min} and all others return at most {@code max}.
     */
    public static float clamp(float value, float min, float max) {
        return value < min ? min : Math.min(value, max);
    }

    /**
     * Clamps the value like Minecraft's former {@code Mth.clamp}.<br>
     * When {@code min} is greater than {@code max}, values below {@code min} return {@code min} and all others return at most {@code max}.
     */
    public static double clamp(double value, double min, double max) {
        return value < min ? min : Math.min(value, max);
    }

    public static double round(double value, int places) {
        if (places < 0) throw new IllegalArgumentException();
        if (!Double.isFinite(value)) return value;
        BigDecimal bd = BigDecimal.valueOf(value);
        bd = bd.setScale(places, RoundingMode.HALF_UP);
        return bd.doubleValue();
    }

    /**
     * Formats finite whole-number doubles as plain integer text without narrowing them to the range of a {@code long}.
     * Non-finite and fractional values retain Java's canonical double representation so callers do not silently change their semantics.
     */
    public static String formatWholeNumber(double value) {
        if (!Double.isFinite(value) || value != Math.rint(value)) return Double.toString(value);
        // The exact double constructor is intentional; valueOf would round large integers through Double.toString before formatting them.
        return new BigDecimal(value).toBigIntegerExact().toString();
    }

}
