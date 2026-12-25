package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;

/**
 * Plays 16-bit samples that get queued in small buffers. Only used by the audio thread.
 */
interface AudioOutput {

    /**
     * Has to get called before every use of the other methods, because the audio device can go away and come back at any time.
     */
    @NotNull
    Status prepare(int sampleRate, int channels);

    /**
     * How many samples per channel one buffer should have.
     */
    int getBufferFrames();

    /**
     * How many more buffers fit into the queue.
     */
    int getFreeBuffers();

    /**
     * @param frames Number of samples per channel, not more than {@link #getBufferFrames()}.
     */
    void queue(short @NotNull [] samples, int frames);

    /**
     * Starts or resumes playing. Also starts again after the output ran out of samples. Does nothing while it plays.
     */
    void play();

    void pause();

    /**
     * Stops and throws all queued samples away.
     */
    void flush();

    /**
     * How many samples per channel of the ones that got queued since the last flush can be heard until now. Moves in steps.
     */
    long getPlayedFrames();

    /**
     * If everything that got queued got played, so the output stopped.
     */
    boolean isDry();

    /**
     * Applies the current volume. Gets called all the time while something plays.
     */
    void updateVolume();

    /**
     * Also changes the pitch.
     */
    void setSpeed(float speed);

    /**
     * Frees everything. The output can get prepared again afterwards.
     */
    void release();

    enum Status {

        /** Everything that got queued before is still there. */
        READY,
        /** The output works, but it's a new one, so it doesn't have the samples that got queued before. */
        RECREATED,
        /** There is no working audio device at the moment. */
        UNAVAILABLE

    }

}
