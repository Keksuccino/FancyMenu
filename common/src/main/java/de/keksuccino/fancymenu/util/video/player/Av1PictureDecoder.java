package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Decoder;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

final class Av1PictureDecoder implements PictureDecoder {

    private final Av1Decoder decoder;

    /**
     * @param sequence The sequence header from the headers of the file, which the video data doesn't have to repeat. NULL if there is none.
     */
    Av1PictureDecoder(@Nullable SequenceHeader sequence) {
        this.decoder = new Av1Decoder(sequence);
    }

    @Override
    public void submit(@NotNull MediaPacket packet, long timestamp) throws VideoFormatException {
        this.decoder.submit(packet.data(), packet.offset(), packet.size(), timestamp);
    }

    @Override
    @Nullable
    public DecodedPicture poll() {
        return this.decoder.poll();
    }

    @Override
    @Nullable
    public DecodedPicture await(long timeoutMillis) throws InterruptedException {
        return this.decoder.await(timeoutMillis);
    }

    @Override
    public int getPendingPictures() {
        return this.decoder.getPendingPictures();
    }

    @Override
    public void reset() {
        this.decoder.reset();
    }

    @Override
    public void setDegradation(@NotNull Av1Decoder.Degradation degradation) {
        this.decoder.setDegradation(degradation);
    }

    @Override
    public void close() {
        this.decoder.close();
    }

}
