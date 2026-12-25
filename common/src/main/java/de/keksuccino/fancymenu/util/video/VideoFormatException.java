package de.keksuccino.fancymenu.util.video;

import org.jetbrains.annotations.NotNull;
import java.io.IOException;
import java.util.Arrays;

/**
 * Thrown when a video can't get played, because it's broken or uses something that isn't supported. The {@link Problem} and its details are made for showing a clear
 * message to the user, the message of the exception itself is only for the log.
 */
@SuppressWarnings("serial")
public class VideoFormatException extends IOException {

    @NotNull
    private final Problem problem;
    private final Object @NotNull [] details;

    public VideoFormatException(@NotNull Problem problem, @NotNull Object... details) {
        super(problem + ((details.length > 0) ? " " + Arrays.toString(details) : ""));
        this.problem = problem;
        this.details = details;
    }

    @NotNull
    public Problem getProblem() {
        return this.problem;
    }

    /**
     * Values for the message, see {@link Problem}.
     */
    public Object @NotNull [] getDetails() {
        return this.details;
    }

    public enum Problem {

        /** The file isn't a WebM file. */
        NOT_WEBM,
        /** The data of the file is broken. Detail: what is broken (technical, not localized). */
        BROKEN_DATA,
        NO_VIDEO_TRACK,
        ENCRYPTED,
        /** Detail: name of the codec, like "VP9". */
        VIDEO_CODEC,
        /** Detail: name of the codec, like "Opus". */
        AUDIO_CODEC,
        /** Detail: number of channels. */
        AUDIO_CHANNELS,
        /** Detail: bits per color channel, 10 or 12. */
        BIT_DEPTH,
        /** Detail: name of the format, "4:4:4" or "4:2:2". */
        CHROMA_FORMAT,
        /** HDR video (PQ or HLG). */
        HDR,
        /** The video is too large. Details: width and height. */
        RESOLUTION

    }

}
