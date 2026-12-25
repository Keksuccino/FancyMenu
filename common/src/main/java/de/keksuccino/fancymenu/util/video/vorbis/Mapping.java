package de.keksuccino.fancymenu.util.video.vorbis;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;

/**
 * A mapping of the setup header (section 4.2.4 of the specification): which floor and residue every channel uses, and which channels are coupled.
 */
final class Mapping {

    /** The channels with the magnitude and the angle of every coupling step. */
    final int[] magnitudes;
    final int[] angles;
    /** The submap of every channel. */
    final int[] submaps;
    /** The floor and the residue of every submap. */
    final Floor[] floors;
    final Residue[] residues;

    Mapping(@NotNull BitReader reader, int channels, @NotNull Floor @NotNull [] allFloors, @NotNull Residue @NotNull [] allResidues) throws VideoFormatException {
        if (reader.require(16) != 0) throw BitReader.broken("mapping has an unknown type");
        int submapCount = reader.requireFlag() ? (reader.require(4) + 1) : 1;
        int couplingSteps = reader.requireFlag() ? (reader.require(8) + 1) : 0;
        this.magnitudes = new int[couplingSteps];
        this.angles = new int[couplingSteps];
        int channelBits = BitReader.ilog(channels - 1);
        for (int i = 0; i < couplingSteps; i++) {
            this.magnitudes[i] = reader.require(channelBits);
            this.angles[i] = reader.require(channelBits);
            if ((this.magnitudes[i] == this.angles[i]) || (this.magnitudes[i] >= channels) || (this.angles[i] >= channels)) throw BitReader.broken("mapping couples invalid channels");
        }
        if (reader.require(2) != 0) throw BitReader.broken("mapping uses a reserved field");
        this.submaps = new int[channels];
        if (submapCount > 1) {
            for (int i = 0; i < channels; i++) {
                this.submaps[i] = reader.require(4);
                if (this.submaps[i] >= submapCount) throw BitReader.broken("mapping uses an invalid submap");
            }
        }
        this.floors = new Floor[submapCount];
        this.residues = new Residue[submapCount];
        for (int i = 0; i < submapCount; i++) {
            reader.require(8); // The unused time configuration
            int floor = reader.require(8);
            int residue = reader.require(8);
            if ((floor >= allFloors.length) || (residue >= allResidues.length)) throw BitReader.broken("mapping uses an invalid floor or residue");
            this.floors[i] = allFloors[floor];
            this.residues[i] = allResidues[residue];
        }
    }

}
