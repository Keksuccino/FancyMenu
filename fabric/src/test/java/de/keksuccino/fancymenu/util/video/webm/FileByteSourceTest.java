package de.keksuccino.fancymenu.util.video.webm;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileByteSourceTest {

    @TempDir
    Path directory;

    @Test
    void readsTheRightBytesAtEveryPosition() throws IOException {
        byte[] data = new byte[700_000];
        Random random = new Random(1);
        random.nextBytes(data);
        byte[] target = new byte[400_000];
        ByteSource source = new FileByteSource(Files.write(this.directory.resolve("video.webm"), data));
        try (source) {
            assertEquals(data.length, source.size());
            int position = 0;
            for (int i = 0; i < 3000; i++) {
                // Small steps forward like when parsing, small and large jumps, and sizes around the size of the buffer
                if (i % 4 == 0) position = random.nextInt(data.length + 10);
                int length = 1 + random.nextInt((i % 10 == 0) ? target.length - 5 : (i % 3 == 0) ? 70_000 : 20);
                int count = source.read(position, target, 5, length);
                if (position >= data.length) {
                    assertEquals(-1, count);
                    continue;
                }
                assertTrue(count > 0 && count <= length);
                assertArrayEquals(Arrays.copyOfRange(data, position, position + count), Arrays.copyOfRange(target, 5, 5 + count));
                position += count;
            }
        }
        assertThrows(IOException.class, () -> source.read(300_000, target, 0, 70_000));
    }

}
