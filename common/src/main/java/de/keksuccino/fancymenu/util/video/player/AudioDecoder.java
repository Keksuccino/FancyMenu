package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;

/**
 * Turns audio packets into 16-bit samples. Only used by one thread.
 */
interface AudioDecoder {

    /**
     * Decodes one packet. The first packet after creating or resetting the decoder can give no samples, because blocks of audio overlap.
     *
     * @return The number of samples per channel, which are in {@link #getSamples()} then.
     * @throws IOException If the packet is broken. Decoding can go on with the next packet.
     */
    int decode(@NotNull MediaPacket packet) throws IOException;

    /**
     * The samples of the last packet, interleaved if there are two channels. The array gets reused by the next packet.
     */
    short @NotNull [] getSamples();

    /**
     * Has to get called before decoding goes on at another position.
     */
    void reset();

}
