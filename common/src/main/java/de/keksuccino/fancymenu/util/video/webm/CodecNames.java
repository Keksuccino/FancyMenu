package de.keksuccino.fancymenu.util.video.webm;

import org.jetbrains.annotations.NotNull;

/**
 * Names of codecs like people know them, for error messages.
 */
final class CodecNames {

    /** Pairs of the start of a Matroska codec ID and the name. The first match counts, so longer IDs have to be in front of shorter ones. */
    private static final String[] NAMES = {
            "V_AV1", "AV1",
            "V_VP8", "VP8",
            "V_VP9", "VP9",
            "V_MPEG4/ISO/AVC", "H.264",
            "V_MPEGH/ISO/HEVC", "H.265",
            "V_MPEGI/ISO/VVC", "H.266",
            "V_MPEG4", "MPEG-4",
            "V_MPEG2", "MPEG-2",
            "V_MPEG1", "MPEG-1",
            "V_THEORA", "Theora",
            "V_PRORES", "ProRes",
            "V_MJPEG", "Motion JPEG",
            "V_MS/VFW", "Video for Windows",
            "A_VORBIS", "Vorbis",
            "A_OPUS", "Opus",
            "A_AAC", "AAC",
            "A_MPEG/L3", "MP3",
            "A_MPEG/L2", "MP2",
            "A_MPEG/L1", "MP1",
            "A_FLAC", "FLAC",
            "A_ALAC", "ALAC",
            "A_PCM", "PCM",
            "A_AC3", "AC-3",
            "A_EAC3", "E-AC-3",
            "A_TRUEHD", "TrueHD",
            "A_DTS", "DTS"
    };

    private CodecNames() {
    }

    /**
     * Unknown codecs get named like their ID, but without the prefix for the track type.
     */
    @NotNull
    static String get(@NotNull String codecId) {
        for (int i = 0; i < NAMES.length; i += 2) {
            if (codecId.startsWith(NAMES[i])) return NAMES[i + 1];
        }
        return codecId.matches("[VA]_.+") ? codecId.substring(2) : codecId;
    }

}
