package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VorbisDecoderTest {

    private final byte[] codecPrivate = VorbisSample.codecPrivate();
    private final List<byte[]> packets = VorbisSample.packets();

    @Test
    void samplesMatchReferenceDecoder() throws VideoFormatException {
        VorbisDecoder decoder = new VorbisDecoder(this.codecPrivate);
        assertEquals(VorbisSample.CHANNELS, decoder.getChannels());
        assertEquals(VorbisSample.SAMPLE_RATE, decoder.getSampleRate());
        assertEquals(1024, decoder.getMaxSamplesPerPacket());

        short[] samples = decode(decoder, this.packets);
        short[] reference = VorbisSample.reference();
        assertTrue(samples.length > ((reference.length - 1) * VorbisSample.REFERENCE_STEP));
        for (int i = 0; i < reference.length; i++) {
            int sample = i * VorbisSample.REFERENCE_STEP;
            // Decoders may round differently
            assertEquals(reference[i], samples[sample], 1.0D, "Sample " + sample);
        }
    }

    @Test
    void decodingFromTheMiddleGivesTheSameSamples() throws VideoFormatException {
        VorbisDecoder decoder = new VorbisDecoder(this.codecPrivate);
        short[] all = decode(decoder, this.packets);
        for (int start = 0; start < this.packets.size(); start++) {
            decoder.reset();
            short[] rest = decode(decoder, this.packets.subList(start, this.packets.size()));
            assertArrayEquals(Arrays.copyOfRange(all, all.length - rest.length, all.length), rest);
        }
    }

    @Test
    void brokenPacketsDoNotBreakLaterPackets() throws VideoFormatException {
        VorbisDecoder decoder = new VorbisDecoder(this.codecPrivate);
        short[] output = createOutput(decoder);
        short[] expected = decode(decoder, this.packets.subList(4, 6));
        Random random = new Random(1L);
        for (int i = 0; i < 3000; i++) {
            byte[] packet = damage(this.packets.get(random.nextInt(this.packets.size())), random);
            int samples = decoder.decode(packet, 0, packet.length, output, 0);
            assertTrue((samples >= 0) && (samples <= decoder.getMaxSamplesPerPacket()));
            if ((i % 100) == 0) {
                decode(decoder, this.packets.subList(4, 5));
                assertArrayEquals(expected, decode(decoder, this.packets.subList(5, 6)));
            }
        }
        decoder.reset();
        // Packets that aren't audio, or that end before the mode is known, get ignored
        decode(decoder, this.packets.subList(4, 5));
        assertEquals(0, decoder.decode(new byte[] { 1, 0, 0 }, 0, 3, output, 0));
        assertArrayEquals(expected, decode(decoder, this.packets.subList(5, 6)));
    }

    @Test
    void brokenHeadersOnlyThrowFormatExceptions() {
        for (int size = 0; size < this.codecPrivate.length; size += 7) {
            byte[] cut = Arrays.copyOf(this.codecPrivate, size);
            assertEquals(VideoFormatException.Problem.BROKEN_DATA, assertThrows(VideoFormatException.class, () -> new VorbisDecoder(cut)).getProblem());
        }
        Random random = new Random(2L);
        for (int i = 0; i < 2000; i++) {
            try {
                new VorbisDecoder(damage(this.codecPrivate, random));
            } catch (VideoFormatException expected) {
                // Everything else fails the test
            }
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {-1, 0, 39, 150_000_000})
    void impossibleSampleRatesAreBroken(int sampleRate) {
        // The sample rate comes right after the number of channels
        ByteBuffer.wrap(this.codecPrivate).order(ByteOrder.LITTLE_ENDIAN).putInt(3 + 7 + 4 + 1, sampleRate);
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> new VorbisDecoder(this.codecPrivate));
        assertEquals(VideoFormatException.Problem.BROKEN_DATA, exception.getProblem());
    }

    @Test
    void moreThanTwoChannelsAreNotSupported() {
        // The number of channels comes after the 3 size bytes, the type and the name of the header and the version
        this.codecPrivate[3 + 7 + 4] = 6;
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> new VorbisDecoder(this.codecPrivate));
        assertEquals(VideoFormatException.Problem.AUDIO_CHANNELS, exception.getProblem());
        assertArrayEquals(new Object[] { 6 }, exception.getDetails());
    }

    private static short[] createOutput(VorbisDecoder decoder) {
        return new short[decoder.getMaxSamplesPerPacket() * decoder.getChannels()];
    }

    private static short[] decode(VorbisDecoder decoder, List<byte[]> packets) {
        short[] output = new short[createOutput(decoder).length * packets.size()];
        int length = 0;
        for (byte[] packet : packets) length += decoder.decode(packet, 0, packet.length, output, length) * decoder.getChannels();
        return Arrays.copyOf(output, length);
    }

    /**
     * Cuts off a part of the data or changes a few bytes.
     */
    private static byte[] damage(byte[] data, Random random) {
        if (random.nextInt(4) == 0) return Arrays.copyOf(data, random.nextInt(data.length));
        byte[] damaged = data.clone();
        for (int i = random.nextInt(4); i >= 0; i--) damaged[random.nextInt(data.length)] = (byte) random.nextInt(256);
        return damaged;
    }

}
