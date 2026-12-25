package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * The content of the identification and the setup header (section 4.2 of the specification). The comment header isn't needed for decoding.
 */
final class VorbisHeaders {

    private static final int HEADER_PACKETS = 3;
    private static final int IDENTIFICATION_HEADER = 1;
    private static final int SETUP_HEADER = 5;
    /** For all codebooks together, see {@link Codebook#size}. Real files stay far below 1% of it. */
    private static final int MAX_CODEBOOKS_SIZE = 1 << 22;

    /** Broken headers can have any sample rate, and players need memory for the samples of a second. Real ones have 8000 to 192000. */
    private static final int MIN_SAMPLE_RATE = 1000;
    private static final int MAX_SAMPLE_RATE = 1_000_000;

    final int channels;
    final int sampleRate;
    final int shortBlockSize;
    final int longBlockSize;
    final Mode[] modes;

    /**
     * @param codecPrivate The three header packets with Xiph lacing: the number of packets minus one, the sizes of all packets except for the last one, and then the packets.
     *                     A size is the sum of all bytes up to the first one that isn't 255.
     */
    VorbisHeaders(byte @NotNull [] codecPrivate) throws VideoFormatException {
        if ((codecPrivate.length == 0) || (codecPrivate[0] != (HEADER_PACKETS - 1))) throw BitReader.broken("header packets are missing");
        int position = 1;
        int[] sizes = new int[HEADER_PACKETS - 1];
        for (int i = 0; i < sizes.length; i++) {
            int value;
            do {
                if ((position >= codecPrivate.length) || (sizes[i] > codecPrivate.length)) throw BitReader.broken("header packets are cut off");
                value = codecPrivate[position++] & 0xFF;
                sizes[i] += value;
            } while (value == 255);
        }
        int setupSize = codecPrivate.length - position - sizes[0] - sizes[1];
        if (setupSize < 0) throw BitReader.broken("header packets are cut off");

        // Section 4.2.2
        BitReader reader = new BitReader();
        startPacket(reader, codecPrivate, position, sizes[0], IDENTIFICATION_HEADER);
        if (reader.require(32) != 0) throw BitReader.broken("version is unknown");
        this.channels = reader.require(8);
        this.sampleRate = reader.require(32);
        for (int i = 0; i < 3; i++) reader.require(32); // Bitrates, only hints
        int shortExponent = reader.require(4);
        int longExponent = reader.require(4);
        if ((this.channels == 0) || (this.sampleRate < MIN_SAMPLE_RATE) || (this.sampleRate > MAX_SAMPLE_RATE) || (shortExponent < 6) || (longExponent > 13) || (shortExponent > longExponent) || !reader.requireFlag()) throw BitReader.broken("identification header has invalid values");
        this.shortBlockSize = 1 << shortExponent;
        this.longBlockSize = 1 << longExponent;
        if (this.channels > VorbisDecoder.MAX_CHANNELS) throw new VideoFormatException(VideoFormatException.Problem.AUDIO_CHANNELS, this.channels);

        startPacket(reader, codecPrivate, codecPrivate.length - setupSize, setupSize, SETUP_HEADER);
        this.modes = this.readSetup(reader);
    }

    /**
     * Section 4.2.1.
     */
    private static void startPacket(@NotNull BitReader reader, byte @NotNull [] data, int offset, int size, int type) throws VideoFormatException {
        reader.start(data, offset, size);
        if (reader.require(8) != type) throw BitReader.broken("header packet has the wrong type");
        for (char c : new char[] { 'v', 'o', 'r', 'b', 'i', 's' }) {
            if (reader.require(8) != c) throw BitReader.broken("header packet has no Vorbis signature");
        }
    }

    /**
     * Section 4.2.4.
     */
    @NotNull
    private Mode @NotNull [] readSetup(@NotNull BitReader reader) throws VideoFormatException {
        Codebook[] codebooks = new Codebook[reader.require(8) + 1];
        int remainingSize = MAX_CODEBOOKS_SIZE;
        for (int i = 0; i < codebooks.length; i++) {
            codebooks[i] = new Codebook(reader, remainingSize);
            remainingSize -= codebooks[i].size;
        }
        int timeTransforms = reader.require(6) + 1;
        for (int i = 0; i < timeTransforms; i++) {
            if (reader.require(16) != 0) throw BitReader.broken("setup header has an unknown time domain transform");
        }
        Floor[] floors = new Floor[reader.require(6) + 1];
        for (int i = 0; i < floors.length; i++) floors[i] = Floor.read(reader, codebooks, this.shortBlockSize / 2, this.longBlockSize / 2);
        Residue[] residues = new Residue[reader.require(6) + 1];
        for (int i = 0; i < residues.length; i++) residues[i] = new Residue(reader, codebooks, this.channels, this.longBlockSize / 2);
        Mapping[] mappings = new Mapping[reader.require(6) + 1];
        for (int i = 0; i < mappings.length; i++) mappings[i] = new Mapping(reader, this.channels, floors, residues);
        Mode[] modes = new Mode[reader.require(6) + 1];
        for (int i = 0; i < modes.length; i++) {
            boolean longBlock = reader.requireFlag();
            int windowType = reader.require(16);
            int transformType = reader.require(16);
            int mapping = reader.require(8);
            if ((windowType != 0) || (transformType != 0) || (mapping >= mappings.length)) throw BitReader.broken("setup header has an invalid mode");
            modes[i] = new Mode(longBlock ? this.longBlockSize : this.shortBlockSize, longBlock, mappings[mapping]);
        }
        if (!reader.requireFlag()) throw BitReader.broken("setup header has no end mark");
        return modes;
    }

    record Mode(int blockSize, boolean longBlock, @NotNull Mapping mapping) {
    }

}
