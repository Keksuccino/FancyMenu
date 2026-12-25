package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeader;
import de.keksuccino.fancymenu.util.video.av1.header.SequenceHeaderParser;
import de.keksuccino.fancymenu.util.video.webm.ByteSource;
import de.keksuccino.fancymenu.util.video.webm.WebmAudioTrack;
import de.keksuccino.fancymenu.util.video.webm.WebmDemuxer;
import de.keksuccino.fancymenu.util.video.webm.WebmPacket.TrackType;
import de.keksuccino.fancymenu.util.video.webm.WebmVideoTrack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.io.IOException;

/**
 * A WebM video with AV1 pictures and Vorbis audio. Every reader has its own demuxer.
 */
final class WebmMedia implements Media {

    /** Transfer functions of HDR videos, see ITU-T H.273. */
    private static final int TRANSFER_PQ = 16;
    private static final int TRANSFER_HLG = 18;

    private final Opener opener;
    private final MediaInfo info;
    @Nullable
    private final SequenceHeader sequence;
    private final byte @Nullable [] audioSetup;
    /** The demuxer that read the headers. The first reader takes it over. */
    @Nullable
    private WebmDemuxer firstDemuxer;

    WebmMedia(@NotNull Opener opener) throws IOException {
        this.opener = opener;
        this.firstDemuxer = new WebmDemuxer(opener.open());
        try {
            WebmVideoTrack video = this.firstDemuxer.getVideoTrack();
            this.sequence = SequenceHeaderParser.parseCodecPrivate(video.codecPrivate());
            checkVideo(video, this.sequence);
            WebmAudioTrack audio = this.firstDemuxer.getAudioTrack();
            VideoFormatException audioProblem = this.firstDemuxer.getAudioProblem();
            VorbisAudioDecoder audioDecoder = null;
            if (audio != null) {
                try {
                    audioDecoder = new VorbisAudioDecoder(audio.codecPrivate());
                } catch (VideoFormatException ex) {
                    audioProblem = ex;
                }
            }
            this.audioSetup = (audioDecoder != null) ? audio.codecPrivate() : null;
            int width = (video.displayWidth() > 0) ? video.displayWidth() : video.width();
            int height = (video.displayHeight() > 0) ? video.displayHeight() : video.height();
            double framesPerSecond = (video.frameDurationNanos() > 0L) ? (1_000_000_000.0D / video.frameDurationNanos()) : 0.0D;
            long duration = Math.max(0L, this.firstDemuxer.getDurationNanos()) / 1000L;
            int sampleRate = (audioDecoder != null) ? audioDecoder.getSampleRate() : 0;
            int channels = (audioDecoder != null) ? audioDecoder.getChannels() : 0;
            this.info = new MediaInfo(width, height, framesPerSecond, duration, sampleRate, channels, audioProblem);
        } catch (Throwable ex) {
            this.close();
            throw ex;
        }
    }

    /**
     * HDR videos can get decoded, but their colors would look wrong.
     */
    private static void checkVideo(@NotNull WebmVideoTrack video, @Nullable SequenceHeader sequence) throws VideoFormatException {
        int transferCharacteristics = video.colorInfo().transferCharacteristics();
        boolean hdr = (transferCharacteristics == TRANSFER_PQ) || (transferCharacteristics == TRANSFER_HLG) || ((sequence != null) && sequence.isHdr());
        if (hdr) throw new VideoFormatException(Problem.HDR);
    }

    @Override
    @NotNull
    public MediaInfo getInfo() {
        return this.info;
    }

    @Override
    @NotNull
    public PacketReader openVideoReader() throws IOException {
        WebmDemuxer demuxer = this.firstDemuxer;
        this.firstDemuxer = null;
        return new WebmPacketReader((demuxer != null) ? demuxer : new WebmDemuxer(this.opener.open()), TrackType.VIDEO);
    }

    @Override
    @NotNull
    public PacketReader openAudioReader() throws IOException {
        return new WebmPacketReader(new WebmDemuxer(this.opener.open()), TrackType.AUDIO);
    }

    @Override
    @NotNull
    public PictureDecoder createPictureDecoder() {
        return new Av1PictureDecoder(this.sequence);
    }

    @Override
    @NotNull
    public AudioDecoder createAudioDecoder() throws IOException {
        if (this.audioSetup == null) throw new IllegalStateException("The video has no audio");
        return new VorbisAudioDecoder(this.audioSetup);
    }

    /**
     * Only closes what no reader took over. Readers get closed on their own.
     */
    @Override
    public void close() {
        WebmDemuxer demuxer = this.firstDemuxer;
        this.firstDemuxer = null;
        if (demuxer == null) return;
        try {
            demuxer.close();
        } catch (IOException ignored) {
            // It only got read, so nothing can get lost
        }
    }

    /**
     * Opens the bytes of the video once more, independent of the ones that got opened before.
     */
    @FunctionalInterface
    interface Opener {

        @NotNull
        ByteSource open() throws IOException;

    }

}
