package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.av1.Av1Decoder;
import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.Closeable;

/**
 * The functions of {@link Av1Decoder} the player uses, see there.
 */
interface PictureDecoder extends Closeable {

    void submit(@NotNull MediaPacket packet, long timestamp) throws VideoFormatException;

    @Nullable
    DecodedPicture poll();

    @Nullable
    DecodedPicture await(long timeoutMillis) throws InterruptedException;

    int getPendingPictures();

    void reset();

    void setDegradation(@NotNull Av1Decoder.Degradation degradation);

    @Override
    void close();

}
