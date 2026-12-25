package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.melody.resources.audio.openal.ALUtils;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTDisconnect;

/**
 * Tells if the OpenAL context of Minecraft can get used right now. Minecraft destroys it and makes a new one when it loads its sound engine again, for example because the
 * audio device or the resource packs changed. Everything that got created in the old context is gone then, but its numbers can belong to sounds of Minecraft in the new one, so
 * they must never get used again.<br>
 * No function of OpenAL may get called before {@link #getCurrent()} returned a context, because LWJGL never works again if it gets used before Minecraft initialized it.
 */
final class OpenAlContext {

    /** If Minecraft is busy with destroying the old context and creating a new one, see {@link VideoSoundEngineReloadHandler}. */
    static volatile boolean reloading;

    private OpenAlContext() {
    }

    /**
     * Returns the context that can get used, or 0 if there is none.
     */
    static long getCurrent() {
        return (!reloading && isSoundEngineLoaded()) ? ALC10.alcGetCurrentContext() : 0L;
    }

    /**
     * If what got created in the context still exists.
     */
    static boolean isAlive(long context) {
        return (context != 0L) && isSoundEngineLoaded() && (ALC10.alcGetCurrentContext() == context);
    }

    /**
     * If the audio device of the context still works. When a device gets unplugged, OpenAL just stops everything that plays on it, until Minecraft notices it and goes on with
     * another device.
     */
    static boolean isDeviceConnected(long context) {
        long device = ALC10.alcGetContextsDevice(context);
        if (device == 0L) return false;
        return !ALC10.alcIsExtensionPresent(device, "ALC_EXT_disconnect") || (ALC10.alcGetInteger(device, EXTDisconnect.ALC_CONNECTED) != 0);
    }

    private static boolean isSoundEngineLoaded() {
        try {
            return ALUtils.isOpenAlReady();
        } catch (RuntimeException ex) {
            // The sound manager of Minecraft doesn't exist yet while the game starts
            return false;
        }
    }

}
