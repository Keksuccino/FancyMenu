package de.keksuccino.fancymenu.util.video.webm;

import org.junit.jupiter.api.Test;
import java.io.IOException;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ClusterFinderTest {

    private static final byte[] ID_BYTES = {0x1F, 0x43, (byte) 0xB6, 0x75};

    @Test
    void findsClustersAtEveryPosition() throws IOException {
        byte[] cluster = WebmWriter.cluster(7);
        Random random = new Random(1);
        for (int i = 0; i < 4000; i++) {
            // The bytes around the clusters are parts of the ID in a random order. Some positions are around the end of the first scanned part of the file, or in larger parts later.
            byte[] garbage = new byte[random.nextInt(12) + ((i % 100 == 0) ? 64 * 1024 - 6 : (i % 4 == 0) ? 1024 - 6 : (i % 4 == 1) ? random.nextInt(9000) : 0)];
            // A complete ID in a lot of garbage could be an intact cluster by chance
            int idBytes = (garbage.length < 12) ? 4 : 3;
            for (int k = 0; k < garbage.length; k++) {
                garbage[k] = ID_BYTES[random.nextInt(idBytes)];
            }
            byte[] file = WebmWriter.join(garbage, cluster, garbage, cluster, garbage);
            ClusterFinder finder = new ClusterFinder(new EbmlReader(new ArrayByteSource(file)));
            int first = garbage.length;
            int second = 2 * garbage.length + cluster.length;

            assertEquals(first, finder.findFirst(0, file.length));
            assertEquals(second, finder.findFirst(first + 1, Long.MAX_VALUE));
            assertEquals(first, finder.findFirst(0, first + 1));
            assertEquals(ClusterFinder.NOT_FOUND, finder.findFirst(0, first));
            assertEquals(ClusterFinder.NOT_FOUND, finder.findFirst(second + 1, Long.MAX_VALUE));
            assertEquals(second, finder.findLast(0, file.length));
            assertEquals(first, finder.findLast(0, second));
            assertEquals(ClusterFinder.NOT_FOUND, finder.findLast(0, first));
            assertEquals(7, finder.readTime(second));
        }
    }

}
