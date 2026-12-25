package de.keksuccino.fancymenu.util.video.webm;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * The tracks of a file that get played.
 *
 * @param audio NULL if the file has no audio track that can get played.
 * @param audioProblem Why the audio of the file can't get played, NULL if there is audio that works or no audio at all.
 */
record TrackSelection(@NotNull TrackEntry video, @Nullable TrackEntry audio, @Nullable VideoFormatException audioProblem) {

    private static final String VIDEO_CODEC_ID = "V_AV1";
    private static final String AUDIO_CODEC_ID = "A_VORBIS";
    /** Broken files can claim to have millions of tracks, and every one of them needs memory. */
    private static final int MAX_TRACKS = 1000;

    /**
     * Reads the Tracks element that the reader is at.
     *
     * @throws VideoFormatException If there is no video track that can get played.
     */
    @NotNull
    static TrackSelection read(@NotNull EbmlReader reader) throws IOException {
        List<TrackEntry> tracks = new ArrayList<>();
        long end = reader.getDataEnd();
        long next;
        for (long child = reader.getDataPosition(); reader.readChild(child, end); child = next) {
            next = reader.getDataEnd();
            if (reader.getId() == ElementIds.TRACK_ENTRY && tracks.size() < MAX_TRACKS) tracks.add(TrackEntry.read(reader, reader.getDataPosition(), next));
        }
        TrackEntry video = select(tracks, TrackEntry.TYPE_VIDEO, VIDEO_CODEC_ID);
        if (video == null) throw new VideoFormatException(Problem.NO_VIDEO_TRACK);
        VideoFormatException videoProblem = getProblem(video, VIDEO_CODEC_ID, Problem.VIDEO_CODEC);
        if (videoProblem != null) throw videoProblem;
        TrackEntry audio = select(tracks, TrackEntry.TYPE_AUDIO, AUDIO_CODEC_ID);
        VideoFormatException audioProblem = (audio != null) ? getProblem(audio, AUDIO_CODEC_ID, Problem.AUDIO_CODEC) : null;
        return new TrackSelection(video, (audioProblem != null) ? null : audio, audioProblem);
    }

    /**
     * Returns the best track of a type. That it can get played matters the most, then that it's enabled, then that it's a default track, then the order in the file.
     */
    @Nullable
    private static TrackEntry select(List<TrackEntry> tracks, int type, String codecId) {
        TrackEntry best = null;
        int bestScore = -1;
        for (TrackEntry track : tracks) {
            if (track.type != type) continue;
            int score = (track.isPlayable(codecId) ? 4 : 0) + (track.enabled ? 2 : 0) + (track.preferred ? 1 : 0);
            if (score > bestScore) {
                best = track;
                bestScore = score;
            }
        }
        return best;
    }

    @Nullable
    private static VideoFormatException getProblem(TrackEntry track, String codecId, Problem codecProblem) {
        if (track.isPlayable(codecId)) return null;
        if (track.encrypted) return new VideoFormatException(Problem.ENCRYPTED);
        if (track.compressed) return new VideoFormatException(Problem.BROKEN_DATA, "unsupported compression of track " + track.number);
        if (track.number <= 0 || track.codecId.isEmpty()) return new VideoFormatException(Problem.BROKEN_DATA, "track without number or codec");
        return new VideoFormatException(codecProblem, CodecNames.get(track.codecId));
    }

}
