package de.keksuccino.fancymenu.util.video.av1;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.header.ObuParser;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeaderParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Timeout;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests the whole decoder with small videos. All steps of decoding depend on each other, so a mistake anywhere changes the MD5 of a video.
 */
@Timeout(60)
class Av1DecoderTest {

    private static final long WAIT_MILLIS = 20000L;

    @Test
    void pixelsMatchReferenceDecoder() throws Exception {
        for (Av1Sample sample : Av1Sample.ALL) {
            try (Av1Decoder decoder = new Av1Decoder()) {
                assertEquals(expected(sample), decode(decoder, sample));
            }
        }
    }

    @Test
    void severalVideosDecodeAtTheSameTime() {
        List<CompletableFuture<Result>> results = new ArrayList<>();
        for (Av1Sample sample : Av1Sample.ALL) {
            results.add(CompletableFuture.supplyAsync(() -> {
                try (Av1Decoder decoder = new Av1Decoder()) {
                    return decode(decoder, sample);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
            }));
        }
        for (int i = 0; i < results.size(); i++) {
            assertEquals(expected(Av1Sample.ALL.get(i)), results.get(i).join());
        }
    }

    @Test
    void picturesKeepTimestampsAndOrder() throws Exception {
        try (Av1Decoder decoder = new Av1Decoder()) {
            List<byte[]> packets = Av1Sample.INTER.packets();
            for (int i = 0; i < packets.size(); i++) {
                decoder.submit(packets.get(i), 0, packets.get(i).length, i * 1000L);
            }
            assertEquals(Av1Sample.INTER.pictures(), decoder.getPendingPictures());
            for (int i = 0; i < Av1Sample.INTER.pictures(); i++) {
                DecodedPicture picture = decoder.await(WAIT_MILLIS);
                assertEquals(i * 1000L, picture.timestamp);
                assertEquals(98, picture.width);
                assertEquals(66, picture.height);
                picture.release();
            }
            assertNull(decoder.await(WAIT_MILLIS));
        }
    }

    @Test
    void decodingStartsAgainAfterReset() throws Exception {
        try (Av1Decoder decoder = new Av1Decoder()) {
            for (int packets = 1; packets < 6; packets++) {
                for (byte[] packet : Av1Sample.INTER.packets().subList(0, packets)) {
                    decoder.submit(packet, 0, packet.length, 0L);
                }
                decoder.reset();
                assertEquals(0, decoder.getPendingPictures());
                assertEquals(expected(Av1Sample.SCALED), decode(decoder, Av1Sample.SCALED));
                decoder.reset();
            }
        }
    }

    @Test
    void aFewBytesCanNotShowAnEndlessNumberOfPictures() throws Exception {
        try (Av1Decoder decoder = new Av1Decoder()) {
            boolean shown = false;
            // Not every reference slot has a frame that can get shown again
            for (int slot = 0; slot < 8; slot++) {
                for (byte[] packet : Av1Sample.GRAIN.packets().subList(0, 4)) {
                    decoder.submit(packet, 0, packet.length, 0L);
                }
                while (decoder.getPendingPictures() > 0) decoder.await(WAIT_MILLIS).release();
                // Frame headers with one byte: show_existing_frame, the slot and the end of the header
                byte[] packet = new byte[3 * 5000];
                for (int i = 0; i < packet.length; i += 3) {
                    packet[i] = 0x1A;
                    packet[i + 1] = 1;
                    packet[i + 2] = (byte) (0x88 | (slot << 4));
                }
                assertThrows(VideoFormatException.class, () -> decoder.submit(packet, 0, packet.length, 0L));
                assertTrue(decoder.getPendingPictures() < 2000);
                shown |= decoder.getPendingPictures() > 0;
                decoder.reset();
            }
            assertTrue(shown);
            assertEquals(expected(Av1Sample.GRAIN), decode(decoder, Av1Sample.GRAIN));
        }
    }

    @Test
    void framesWithoutTheirReferencesGetDropped() throws Exception {
        try (Av1Decoder decoder = new Av1Decoder(sequenceOf(Av1Sample.INTER))) {
            List<byte[]> packets = Av1Sample.INTER.packets();
            for (byte[] packet : packets.subList(1, packets.size())) {
                decoder.submit(packet, 0, packet.length, 0L);
            }
            assertNull(decoder.await(WAIT_MILLIS));
            assertEquals(expected(Av1Sample.INTER), decode(decoder, Av1Sample.INTER));
        }
    }

    @Test
    void brokenDataNeverBreaksTheDecoder() throws Exception {
        Random random = new Random(5);
        try (Av1Decoder decoder = new Av1Decoder()) {
            for (int i = 0; i < 150; i++) {
                for (byte[] packet : Av1Sample.ALL.get(i % Av1Sample.ALL.size()).packets()) {
                    byte[] broken = packet.clone();
                    if (random.nextInt(3) == 0) {
                        for (int j = random.nextInt(4); j >= 0; j--) {
                            broken[random.nextInt(broken.length)] = (byte) random.nextInt();
                        }
                    }
                    int size = (random.nextInt(10) == 0) ? random.nextInt(broken.length) : broken.length;
                    try {
                        decoder.submit(broken, 0, size, 0L);
                    } catch (VideoFormatException ignored) {
                        // Expected, the decoder has to go on with the next key frame
                    }
                    for (DecodedPicture picture = decoder.poll(); picture != null; picture = decoder.poll()) {
                        picture.release();
                    }
                }
            }
            decoder.reset();
            assertEquals(expected(Av1Sample.SCREEN), decode(decoder, Av1Sample.SCREEN));
        }
    }

    /**
     * Worker threads find the problem, so the decoder tells about it with one of the next packets.
     *
     * @param wait If every packet gets decoded before the next one comes.
     * @param keyFrameNext If the next key frame comes right after the broken frame, so it's the packet that tells about the problem.
     */
    @ParameterizedTest(name = "wait: {0}, key frame next: {1}")
    @CsvSource({"true, false", "false, false", "true, true", "false, true"})
    void onlyFramesThatNeedABrokenOneGetLost(boolean wait, boolean keyFrameNext) throws Exception {
        int broken = 3;
        int nextKeyFrame = 6;
        List<byte[]> packets = Av1Sample.SCREEN.packets();
        String[] exact = new String[packets.size()];
        try (Av1Decoder decoder = new Av1Decoder()) {
            for (int i = 0; i < packets.size(); i++) decoder.submit(packets.get(i), 0, packets.get(i).length, i);
            collectHashes(decoder, exact);
        }
        // An invalid vector for an intra block copy, while the headers are still fine
        packets.get(broken)[4] = 22;
        String[] hashes = new String[packets.size()];
        int problems = 0;
        try (Av1Decoder decoder = new Av1Decoder()) {
            for (int i = 0; i < packets.size(); i++) {
                if (keyFrameNext && (i > broken) && (i < nextKeyFrame)) continue;
                try {
                    decoder.submit(packets.get(i), 0, packets.get(i).length, i);
                } catch (VideoFormatException ex) {
                    problems++;
                }
                if (wait) collectHashes(decoder, hashes);
            }
            collectHashes(decoder, hashes);
        }
        if (wait) assertEquals(1, problems);
        for (int i = 0; i < hashes.length; i++) {
            if (i == broken) {
                assertNull(hashes[i]);
            } else if ((i < broken) || (i >= nextKeyFrame) || (hashes[i] != null)) {
                assertEquals(exact[i], hashes[i], "Picture " + i);
            }
        }
    }

    /**
     * Waits for all pictures and puts the hashes of their pixels at the index that is their timestamp.
     */
    private static void collectHashes(Av1Decoder decoder, String[] hashes) throws Exception {
        for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
            hashes[(int) picture.timestamp] = hash(picture);
            picture.release();
        }
    }

    private static String hash(DecodedPicture picture) throws NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        addPixels(digest, picture);
        return HexFormat.of().formatHex(digest.digest());
    }

    @Test
    void degradationKeepsReferenceFramesExact() throws Exception {
        List<String> exact = pictureHashes(Av1Decoder.Degradation.NONE);
        List<String> unfiltered = pictureHashes(Av1Decoder.Degradation.SKIP_FILTERS);
        List<String> withoutUnused = pictureHashes(Av1Decoder.Degradation.SKIP_FRAMES);
        assertEquals(exact.size(), unfiltered.size());
        assertNotEquals(exact, unfiltered);
        assertEquals(9, withoutUnused.size());
        assertTrue(exact.containsAll(withoutUnused));
        assertTrue(unfiltered.containsAll(withoutUnused));
    }

    @Test
    void closingWhileDecodingEndsEverything() throws Exception {
        for (int packets = 1; packets <= 8; packets++) {
            Av1Decoder decoder = new Av1Decoder();
            for (byte[] packet : Av1Sample.INTER.packets().subList(0, packets)) {
                decoder.submit(packet, 0, packet.length, 0L);
            }
            DecodedPicture picture = decoder.await(WAIT_MILLIS);
            decoder.close();
            decoder.close();
            picture.release();
            assertNull(decoder.await(WAIT_MILLIS));
            decoder.submit(Av1Sample.INTER.packets().get(0), 0, Av1Sample.INTER.packets().get(0).length, 0L);
            assertNull(decoder.poll());
        }
    }

    @Test
    void unsupportedVideosSayWhy() {
        // Sequence header OBUs of a 10-bit 4:2:0 video and of an 8-bit 4:4:4 video with a size of 16x16
        assertProblem(VideoFormatException.Problem.BIT_DEPTH, 10, sequenceHeader(0, true));
        assertProblem(VideoFormatException.Problem.CHROMA_FORMAT, "4:4:4", sequenceHeader(1, false));
    }

    private static void assertProblem(VideoFormatException.Problem problem, Object detail, byte[] data) {
        try (Av1Decoder decoder = new Av1Decoder()) {
            VideoFormatException exception = assertThrows(VideoFormatException.class, () -> decoder.submit(data, 0, data.length, 0L));
            assertSame(problem, exception.getProblem());
            assertEquals(detail, exception.getDetails()[0]);
        }
    }

    /**
     * Writes a sequence header with reduced_still_picture_header, the shortest kind there is.
     */
    private static byte[] sequenceHeader(int profile, boolean highBitDepth) {
        StringBuilder bits = new StringBuilder();
        bits.append(toBits(profile, 3)).append("11").append(toBits(0, 5));
        bits.append(toBits(3, 4)).append(toBits(3, 4)).append(toBits(15, 4)).append(toBits(15, 4));
        // Superblock size, filter intra, intra edge filter, super resolution, CDEF and loop restoration
        bits.append("000000");
        bits.append(highBitDepth ? '1' : '0');
        // Monochrome doesn't exist in profile 1. No color description and limited range follow, and the chroma position for 4:2:0.
        bits.append((profile == 1) ? "00" : "00000");
        // Separate quantizers for U and V, film grain and the trailing bit
        bits.append("001");
        while ((bits.length() % 8) != 0) bits.append('0');
        byte[] data = new byte[2 + (bits.length() / 8)];
        data[0] = 0x0A;
        data[1] = (byte) (bits.length() / 8);
        for (int i = 0; i < bits.length(); i += 8) {
            data[2 + (i / 8)] = (byte) Integer.parseInt(bits.substring(i, i + 8), 2);
        }
        return data;
    }

    private static String toBits(int value, int count) {
        String bits = Integer.toBinaryString(value);
        return "0".repeat(count - bits.length()) + bits;
    }

    private static SequenceHeader sequenceOf(Av1Sample sample) throws VideoFormatException {
        byte[] packet = sample.packets().get(0);
        ObuParser obus = new ObuParser(packet, 0, packet.length);
        while (obus.next(0)) {
            if (obus.getType() == ObuParser.OBU_SEQUENCE_HEADER) return SequenceHeaderParser.parse(packet, obus.getPayloadOffset(), obus.getPayloadSize());
        }
        throw new IllegalStateException();
    }

    private static List<String> pictureHashes(Av1Decoder.Degradation degradation) throws Exception {
        List<String> hashes = new ArrayList<>();
        try (Av1Decoder decoder = new Av1Decoder()) {
            decoder.setDegradation(degradation);
            for (byte[] packet : Av1Sample.UNUSED_FRAMES.packets()) {
                decoder.submit(packet, 0, packet.length, 0L);
            }
            for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
                hashes.add(hash(picture));
                picture.release();
            }
        }
        return hashes;
    }

    private static Result expected(Av1Sample sample) {
        return new Result(sample.md5(), sample.pictures());
    }

    private static Result decode(Av1Decoder decoder, Av1Sample sample) throws VideoFormatException, InterruptedException, NoSuchAlgorithmException {
        MessageDigest digest = MessageDigest.getInstance("MD5");
        int pictures = 0;
        for (byte[] packet : sample.packets()) {
            decoder.submit(packet, 0, packet.length, 0L);
        }
        for (DecodedPicture picture = decoder.await(WAIT_MILLIS); picture != null; picture = decoder.await(WAIT_MILLIS)) {
            addPixels(digest, picture);
            picture.release();
            pictures++;
        }
        return new Result(HexFormat.of().formatHex(digest.digest()), pictures);
    }

    private static void addPixels(MessageDigest digest, DecodedPicture picture) {
        for (int plane = 0; plane < picture.frame.numPlanes; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            int width = (picture.width + shift) >> shift;
            for (int y = 0; y < ((picture.height + shift) >> shift); y++) {
                digest.update(picture.frame.planes[plane], Av1Frame.ORIGIN + (y * picture.frame.strides[plane]), width);
            }
        }
    }

    private record Result(String md5, int pictures) {
    }

}
