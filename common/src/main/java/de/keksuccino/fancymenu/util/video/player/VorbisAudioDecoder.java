package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.vorbis.VorbisDecoder;
import org.jetbrains.annotations.NotNull;

final class VorbisAudioDecoder implements AudioDecoder {

    private final VorbisDecoder decoder;
    private final short[] samples;

    VorbisAudioDecoder(byte @NotNull [] codecPrivate) throws VideoFormatException {
        this.decoder = new VorbisDecoder(codecPrivate);
        this.samples = new short[this.decoder.getMaxSamplesPerPacket() * this.decoder.getChannels()];
    }

    int getSampleRate() {
        return this.decoder.getSampleRate();
    }

    int getChannels() {
        return this.decoder.getChannels();
    }

    @Override
    public int decode(@NotNull MediaPacket packet) {
        return this.decoder.decode(packet.data(), packet.offset(), packet.size(), this.samples, 0);
    }

    @Override
    public short @NotNull [] getSamples() {
        return this.samples;
    }

    @Override
    public void reset() {
        this.decoder.reset();
    }

}
