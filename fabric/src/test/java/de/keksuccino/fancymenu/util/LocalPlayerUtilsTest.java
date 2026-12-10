package de.keksuccino.fancymenu.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LocalPlayerUtilsTest {

    private static final int NO_ABSORPTION_EFFECT = -1;

    @Test
    void maxAbsorptionIsWhatTheAbsorptionEffectGives() {
        assertEquals(4.0F, LocalPlayerUtils.getMaxAbsorption(4.0F, 0));
        assertEquals(8.0F, LocalPlayerUtils.getMaxAbsorption(8.0F, 1));
        assertEquals(16.0F, LocalPlayerUtils.getMaxAbsorption(16.0F, 3));
        assertEquals(1024.0F, LocalPlayerUtils.getMaxAbsorption(1024.0F, 255));
    }

    @Test
    void maxAbsorptionStaysTheSameWhenDamageLowersTheAbsorption() {
        assertEquals(4.0F, LocalPlayerUtils.getMaxAbsorption(1.5F, 0));
        assertEquals(16.0F, LocalPlayerUtils.getMaxAbsorption(10.0F, 3));
        assertEquals(16.0F, LocalPlayerUtils.getMaxAbsorption(0.0F, 3));
    }

    @Test
    void maxAbsorptionIsNeverLowerThanTheCurrentAbsorption() {
        assertEquals(10.0F, LocalPlayerUtils.getMaxAbsorption(10.0F, 0));
        assertEquals(6.0F, LocalPlayerUtils.getMaxAbsorption(6.0F, NO_ABSORPTION_EFFECT));
    }

    @Test
    void maxAbsorptionIsZeroWithoutAbsorption() {
        assertEquals(0.0F, LocalPlayerUtils.getMaxAbsorption(0.0F, NO_ABSORPTION_EFFECT));
    }

}
