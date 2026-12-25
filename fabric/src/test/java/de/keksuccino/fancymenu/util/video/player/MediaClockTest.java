package de.keksuccino.fancymenu.util.video.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MediaClockTest {

    private static final long MILLI = 1_000_000L;

    @Test
    void differencesToTheSoundGetCorrectedSlowly() {
        MediaClock clock = new MediaClock();
        clock.set(5000L, 0L);
        clock.start(0L);
        long last = 5000L;
        for (int i = 1; i <= 5000; i++) {
            // The sound is 90 ms ahead and only tells its position in steps of 20 ms
            long position = 95_000L + (i * 1000L);
            if ((i % 10) != 0) continue;
            clock.measure(position - (position % 20_000L), i * MILLI);
            long time = clock.get(i * MILLI);
            assertTrue(((time - last) >= 9490L) && ((time - last) <= 10_510L), "The clock moved by " + (time - last) + " in 10 milliseconds");
            last = time;
        }
        // The steps make the position 10 ms too low on average
        assertEquals(5_085_000L, last, 3000.0D);
    }

    @Test
    void onlyLargeDifferencesThatStayGetCorrectedAtOnce() {
        MediaClock clock = new MediaClock();
        clock.start(0L);
        long difference = MediaClock.MAX_DRIFT + 20_000L;
        for (int i = 1; i <= 20; i++) {
            long position = i * 10_000L;
            clock.measure(((i % MediaClock.MIN_LARGE_DIFFERENCES) == 0) ? position : (position + difference), i * 10L * MILLI);
            assertEquals(position, clock.get(i * 10L * MILLI), 10_000.0D);
        }
        for (int i = 21; i <= 23; i++) clock.measure((i * 10_000L) + difference, i * 10L * MILLI);
        assertEquals(230_000L + difference, clock.get(230L * MILLI));
        assertEquals(231_000L + difference, clock.get(231L * MILLI));
    }

    @Test
    void theLimitStopsTheClockUntilItMoves() {
        MediaClock clock = new MediaClock();
        clock.start(0L);
        clock.setLimit(20_000L, 0L);
        assertEquals(20_000L, clock.get(500L * MILLI));
        clock.setLimit(30_000L, 500L * MILLI);
        assertEquals(25_000L, clock.get(505L * MILLI));
        clock.stop(506L * MILLI);
        assertEquals(26_000L, clock.get(900L * MILLI));
        clock.setSpeed(2.0D, 900L * MILLI);
        clock.start(900L * MILLI);
        assertEquals(28_000L, clock.get(901L * MILLI));
    }

}
