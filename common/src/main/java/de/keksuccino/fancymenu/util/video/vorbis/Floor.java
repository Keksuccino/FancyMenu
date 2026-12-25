package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * A floor configuration of the setup header. A floor is the rough curve of the spectrum of one channel, the residue gets multiplied with it. Not thread-safe, because it
 * owns its scratch memory.
 */
abstract class Floor {

    /** Converts dB to the exponent of e. The specification only has this short version of ln(10) / 20, also for the table of floor 1. */
    static final double DECIBEL = 0.11512925D;

    /**
     * Reads the type and the configuration of a floor from the setup header.
     */
    @NotNull
    static Floor read(@NotNull BitReader reader, @NotNull Codebook @NotNull [] codebooks, int shortLength, int longLength) throws VideoFormatException {
        return switch (reader.require(16)) {
            case 0 -> new Floor0(reader, codebooks, shortLength, longLength);
            case 1 -> new Floor1(reader, codebooks);
            default -> throw BitReader.broken("floor has an unknown type");
        };
    }

    /**
     * Reads the floor of one channel from an audio packet and calculates its curve.
     *
     * @param curve Gets the curve, linear and not in dB.
     * @param length Number of values of the curve, half of the block size.
     * @return False if the floor is unused, which also happens when the packet ends in it. The channel is silent then and the curve has no useful content.
     */
    abstract boolean decode(@NotNull BitReader reader, float @NotNull [] curve, int length);

}
