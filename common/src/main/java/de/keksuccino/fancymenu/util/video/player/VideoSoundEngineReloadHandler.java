package de.keksuccino.fancymenu.util.video.player;

/**
 * Has to get called right before and after Minecraft loads its sound engine again, which replaces the OpenAL context. The videos go on playing without sound in the meantime.
 */
public final class VideoSoundEngineReloadHandler {

    private VideoSoundEngineReloadHandler() {
    }

    /**
     * Frees everything the videos have in the old context, and makes sure that they don't use OpenAL until {@link #afterSoundEngineReload()}.
     */
    public static void beforeSoundEngineReload() {
        OpenAlContext.reloading = true;
        AudioThread.INSTANCE.releaseOutputs();
    }

    public static void afterSoundEngineReload() {
        OpenAlContext.reloading = false;
    }

}
