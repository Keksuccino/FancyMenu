package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.Arrays;

/**
 * Decodes Vorbis I audio, the packets of one audio track of a WebM file, to 16-bit samples. Not thread-safe.<br><br>
 *
 * Every packet is a block of samples that overlaps with its neighbors. So the first packet after creating the decoder and after {@link #reset()} gives no samples, it's only
 * needed for the next one. After that, every packet gives a quarter of its own block size plus a quarter of the previous block size.
 */
public final class VorbisDecoder {

    static final int MAX_CHANNELS = 2;

    private final VorbisHeaders headers;
    private final int modeBits;
    private final BitReader reader = new BitReader();
    private final InverseMdct shortMdct;
    private final InverseMdct longMdct;
    private final OverlapAdd overlapAdd;
    /** The spectrum of every channel, which later gets replaced with its samples. */
    private float[][] spectrums;
    /** The samples of the previous block, for the overlap. */
    private float[][] previousSamples;
    /** Half of the previous block size, or 0 if there is none. */
    private int previousLength;
    private final float[][] floorCurves;
    /** If the floor of a channel is unused, which means that it's silent. */
    private final boolean[] silent;
    /** If the residue of a channel isn't in the packet. */
    private final boolean[] unusedResidues;
    /** The channels of one submap. */
    private final float[][] submapSpectrums;
    private final boolean[] submapUnused;
    private final float[] work;

    /**
     * @param codecPrivate The codec private data of the WebM track, which has the three Vorbis headers.
     */
    public VorbisDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.headers = new VorbisHeaders(codecPrivate);
        this.modeBits = BitReader.ilog(this.headers.modes.length - 1);
        this.shortMdct = new InverseMdct(this.headers.shortBlockSize);
        this.longMdct = (this.headers.longBlockSize == this.headers.shortBlockSize) ? this.shortMdct : new InverseMdct(this.headers.longBlockSize);
        this.overlapAdd = new OverlapAdd(this.headers.shortBlockSize, this.headers.longBlockSize);
        int channels = this.headers.channels;
        int maxLength = this.headers.longBlockSize / 2;
        this.spectrums = new float[channels][maxLength];
        this.previousSamples = new float[channels][maxLength];
        this.floorCurves = new float[channels][maxLength];
        this.silent = new boolean[channels];
        this.unusedResidues = new boolean[channels];
        this.submapSpectrums = new float[channels][];
        this.submapUnused = new boolean[channels];
        this.work = new float[maxLength];
    }

    public int getChannels() {
        return this.headers.channels;
    }

    /**
     * Samples per second and channel.
     */
    public int getSampleRate() {
        return this.headers.sampleRate;
    }

    /**
     * The largest number of samples per channel that {@link #decode(byte[], int, int, short[], int)} can write for one packet.
     */
    public int getMaxSamplesPerPacket() {
        return this.headers.longBlockSize / 2;
    }

    /**
     * Forgets the previous packet. Has to be called before decoding continues at a different position.
     */
    public void reset() {
        this.previousLength = 0;
    }

    /**
     * Decodes an audio packet (section 4.3 of the specification).
     *
     * @param output Gets the samples, with the channels interleaved. There has to be enough space for {@link #getMaxSamplesPerPacket()} samples per channel.
     * @return The number of samples per channel. It's 0 for the first packet after a reset and for broken packets, which are ignored.
     */
    public int decode(byte @NotNull [] packet, int offset, int size, short @NotNull [] output, int outputOffset) {
        VorbisHeaders.Mode mode = this.startPacket(packet, offset, size);
        if (mode == null) return 0;
        int length = mode.blockSize() / 2;
        this.readSpectrums(mode.mapping(), length);

        int channels = this.headers.channels;
        InverseMdct mdct = (mode.blockSize() == this.headers.longBlockSize) ? this.longMdct : this.shortMdct;
        for (int channel = 0; channel < channels; channel++) {
            // The transform of silence is silence
            if (!this.silent[channel]) mdct.transform(this.spectrums[channel], this.work);
        }

        int samples = 0;
        if (this.previousLength != 0) {
            samples = (this.previousLength + length) / 2;
            for (int channel = 0; channel < channels; channel++) {
                this.overlapAdd.write(this.previousSamples[channel], this.previousLength, this.spectrums[channel], length, output, outputOffset + channel, channels);
            }
        }
        float[][] current = this.spectrums;
        this.spectrums = this.previousSamples;
        this.previousSamples = current;
        this.previousLength = length;
        return samples;
    }

    /**
     * Section 4.3.1.
     *
     * @return The mode of the packet, or null if the packet is broken.
     */
    @Nullable
    private VorbisHeaders.Mode startPacket(byte @NotNull [] packet, int offset, int size) {
        BitReader reader = this.reader;
        reader.start(packet, offset, size);
        boolean audio = reader.read(1) == 0;
        int number = reader.read(this.modeBits);
        if (!audio || (number >= this.headers.modes.length)) return null;
        VorbisHeaders.Mode mode = this.headers.modes[number];
        // The window flags aren't needed, see OverlapAdd
        if (mode.longBlock()) reader.read(2);
        return reader.isExhausted() ? null : mode;
    }

    /**
     * Sections 4.3.2 to 4.3.6. Silent channels get a spectrum of zeros.
     */
    private void readSpectrums(@NotNull Mapping mapping, int length) {
        for (int channel = 0; channel < this.silent.length; channel++) {
            this.silent[channel] = !mapping.floors[mapping.submaps[channel]].decode(this.reader, this.floorCurves[channel], length);
            this.unusedResidues[channel] = this.silent[channel];
            Arrays.fill(this.spectrums[channel], 0, length, 0.0F);
        }
        for (int i = 0; i < mapping.magnitudes.length; i++) {
            // The residue of a coupled channel is needed if only one of both channels is silent
            boolean unused = this.unusedResidues[mapping.magnitudes[i]] && this.unusedResidues[mapping.angles[i]];
            this.unusedResidues[mapping.magnitudes[i]] = unused;
            this.unusedResidues[mapping.angles[i]] = unused;
        }
        for (int submap = 0; submap < mapping.residues.length; submap++) {
            int count = 0;
            for (int channel = 0; channel < this.silent.length; channel++) {
                if (mapping.submaps[channel] != submap) continue;
                this.submapSpectrums[count] = this.spectrums[channel];
                this.submapUnused[count++] = this.unusedResidues[channel];
            }
            mapping.residues[submap].decode(this.reader, this.submapSpectrums, this.submapUnused, count, length);
        }
        for (int i = mapping.magnitudes.length - 1; i >= 0; i--) decouple(this.spectrums[mapping.magnitudes[i]], this.spectrums[mapping.angles[i]], length);
        for (int channel = 0; channel < this.silent.length; channel++) {
            if (this.silent[channel]) {
                Arrays.fill(this.spectrums[channel], 0, length, 0.0F);
            } else {
                multiply(this.spectrums[channel], this.floorCurves[channel], length);
            }
        }
    }

    /**
     * Section 4.3.5: calculates two channels from their magnitude and angle.
     */
    private static void decouple(float @NotNull [] magnitudes, float @NotNull [] angles, int length) {
        for (int i = 0; i < length; i++) {
            float magnitude = magnitudes[i];
            float angle = angles[i];
            float other = (magnitude > 0.0F) ? angle : -angle;
            if (angle > 0.0F) {
                angles[i] = magnitude - other;
            } else {
                magnitudes[i] = magnitude + other;
                angles[i] = magnitude;
            }
        }
    }

    private static void multiply(float @NotNull [] spectrum, float @NotNull [] curve, int length) {
        for (int i = 0; i < length; i++) spectrum[i] *= curve[i];
    }

}
