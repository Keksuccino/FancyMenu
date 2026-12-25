package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a video file tells about itself before anything gets decoded.
 *
 * @param width Width the video should get shown with, 0 if unknown.
 * @param height Height the video should get shown with, 0 if unknown.
 * @param framesPerSecond 0 if unknown.
 * @param duration In microseconds, 0 if unknown.
 * @param sampleRate 0 if there is no audio that can get played.
 * @param channels Number of audio channels, 1 or 2, or 0 if there is no audio that can get played.
 * @param audioProblem Why the audio of the video can't get played, NULL if everything is fine or if there is no audio.
 */
record MediaInfo(int width, int height, double framesPerSecond, long duration, int sampleRate, int channels, @Nullable VideoFormatException audioProblem) {

    boolean hasAudio() {
        return this.channels > 0;
    }

    @NotNull
    MediaInfo withSize(int width, int height) {
        return new MediaInfo(width, height, this.framesPerSecond, this.duration, this.sampleRate, this.channels, this.audioProblem);
    }

}
