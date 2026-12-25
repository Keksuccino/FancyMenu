package de.keksuccino.fancymenu.util.video.av1.frame;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class Av1FramePoolTest {

    @Test
    void framesOfASequenceShareTheirMemory() {
        Av1FramePool pool = new Av1FramePool();
        Av1Frame wide = pool.acquire(640, 128, 3);
        assertSize(640, 128, wide);
        // Both sizes are part of the same video, so its frames get as large as both of them together
        Av1Frame tall = pool.acquire(128, 640, 3);
        assertSize(640, 640, tall);
        wide.release();
        tall.release();
        assertSame(tall, pool.acquire(300, 300, 3));
        assertNotSame(wide, pool.acquire(640, 128, 3));
    }

    @Test
    void framesOfTheSequenceBeforeDoNotChangeTheSizeOfTheNextOne() {
        Av1FramePool pool = new Av1FramePool();
        Av1Frame wide = pool.acquire(640, 128, 3);
        pool.startSequence();
        // Film grain can get added to an old picture after the next sequence started
        Av1Frame copy = pool.acquireLike(wide);
        assertSize(640, 128, copy);
        Av1Frame tall = pool.acquire(128, 640, 3);
        assertSize(128, 640, tall);
        copy.release();
        wide.release();
        assertSize(128, 640, pool.acquire(128, 640, 3));
        tall.release();
        assertSame(tall, pool.acquireLike(tall));
    }

    private static void assertSize(int width, int height, @NotNull Av1Frame frame) {
        assertEquals(width + "x" + height, frame.alignedWidth + "x" + frame.alignedHeight);
    }

}
