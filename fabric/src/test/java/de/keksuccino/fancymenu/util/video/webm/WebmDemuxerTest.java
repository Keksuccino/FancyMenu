package de.keksuccino.fancymenu.util.video.webm;

import de.keksuccino.fancymenu.util.video.VideoFormatException;
import de.keksuccino.fancymenu.util.video.VideoFormatException.Problem;
import de.keksuccino.fancymenu.util.video.webm.WebmPacket.TrackType;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import static de.keksuccino.fancymenu.util.video.webm.WebmWriter.*;
import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class WebmDemuxerTest {

    private static final long NANOS_PER_MILLI = 1_000_000;
    private static final int FRAMES = 600;
    private static final int FRAME_MILLIS = 40;
    private static final int FRAMES_PER_CLUSTER = 10;
    /** Doesn't fit to the size of the clusters, so there are clusters with a key frame in the middle and clusters without one. */
    private static final int KEY_FRAME_DISTANCE = 25;

    @Test
    void readsTheBlocksOfBothTracks() throws IOException {
        byte[] group = element(ElementIds.BLOCK_GROUP, number(ElementIds.BLOCK_DURATION, 7), element(ElementIds.REFERENCE_BLOCK, new byte[]{-40}), element(ElementIds.BLOCK, block(VIDEO, 40, 0, data(300, 2))));
        byte[] lastGroup = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(AUDIO, -20, 0, data(5, 4))), element(ElementIds.DISCARD_PADDING, new byte[]{-1, 0}));
        WebmDemuxer demuxer = open(tracks(), cluster(1000, simpleBlock(VIDEO, 0, true, data(200, 1)), simpleBlock(3, 0, true, data(9, 9)), group, simpleBlock(AUDIO, 10, true, data(20, 3))), cluster(1100, lastGroup));

        assertPacket(demuxer.readPacket(), "VIDEO 1000 0 0 key", data(200, 1));
        assertPacket(demuxer.readPacket(), "VIDEO 1040 7 0 -", data(300, 2));
        assertPacket(demuxer.readPacket(), "AUDIO 1010 0 0 key", data(20, 3));
        assertPacket(demuxer.readPacket(), "AUDIO 1080 0 -256 key", data(5, 4));
        assertNull(demuxer.readPacket());
        assertNull(demuxer.readPacket());

        demuxer.seek(0);
        demuxer.setTrack(TrackType.AUDIO);
        assertPacket(demuxer.readPacket(), "AUDIO 1010 0 0 key", data(20, 3));
        assertPacket(demuxer.readPacket(), "AUDIO 1080 0 -256 key", data(5, 4));
        assertNull(demuxer.readPacket());
    }

    @ParameterizedTest
    @CsvSource({"2, 03 05 FF0A 07, 5 265 7 11", "4, 03, 50 50 50 50", "6, 03 85 612B BC, 5 305 302 20"})
    void splitsBlocksWithSeveralFrames(int lacing, String lacingHeader, String frameSizes) throws IOException {
        int[] sizes = Arrays.stream(frameSizes.split(" ")).mapToInt(Integer::parseInt).toArray();
        byte[] payload = HexFormat.of().parseHex(lacingHeader.replace(" ", ""));
        for (int i = 0; i < sizes.length; i++) {
            payload = join(payload, data(sizes[i], i));
        }
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, "A_VORBIS", number(ElementIds.DEFAULT_DURATION, 3 * NANOS_PER_MILLI)));
        byte[] brokenPayload = Arrays.copyOf(payload, 6);
        WebmDemuxer demuxer = open(tracks, cluster(100, element(ElementIds.SIMPLE_BLOCK, block(AUDIO, 0, 0x80 | lacing, payload)), element(ElementIds.SIMPLE_BLOCK, block(AUDIO, 0, 0x80 | lacing, brokenPayload))));

        for (int i = 0; i < sizes.length; i++) {
            assertPacket(demuxer.readPacket(), "AUDIO " + (100 + i * 3) + " 3 0 key", data(sizes[i], i));
        }
        assertNull(demuxer.readPacket());
    }

    @Test
    void readsTheSettingsOfTheTracks() throws IOException {
        byte[] video = element(ElementIds.VIDEO, number(ElementIds.PIXEL_WIDTH, 1440), number(ElementIds.PIXEL_HEIGHT, 1080), number(ElementIds.DISPLAY_WIDTH, 16), number(ElementIds.DISPLAY_HEIGHT, 9), number(ElementIds.DISPLAY_UNIT, 3),
                element(ElementIds.COLOUR, number(ElementIds.MATRIX_COEFFICIENTS, 1), number(ElementIds.RANGE, 2), number(ElementIds.PRIMARIES, 9), number(ElementIds.TRANSFER_CHARACTERISTICS, 16)));
        byte[] audio = element(ElementIds.AUDIO, decimal(ElementIds.SAMPLING_FREQUENCY, 48000), number(ElementIds.CHANNELS, 6));
        byte[] tracks = element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1", video, number(ElementIds.DEFAULT_DURATION, 40)),
                track(AUDIO, 2, "A_VORBIS", number(ElementIds.CODEC_DELAY, 5 * NANOS_PER_MILLI), number(ElementIds.SEEK_PRE_ROLL, 80), element(ElementIds.CODEC_PRIVATE, data(9, 1)), audio));
        WebmDemuxer demuxer = open(info(2500), tracks, cluster(0, simpleBlock(AUDIO, 0, true, data(5, 1))));

        WebmVideoTrack videoTrack = demuxer.getVideoTrack();
        assertEquals(List.of(1440, 1080, 1920, 1080, 40L), List.of(videoTrack.width(), videoTrack.height(), videoTrack.displayWidth(), videoTrack.displayHeight(), videoTrack.frameDurationNanos()));
        assertEquals(new WebmColorInfo(9, 16, 1, 2, 0), videoTrack.colorInfo());
        WebmAudioTrack audioTrack = demuxer.getAudioTrack();
        assertEquals(List.of(48000.0, 6, 5 * NANOS_PER_MILLI, 80L), List.of(audioTrack.sampleRate(), audioTrack.channels(), audioTrack.codecDelayNanos(), audioTrack.seekPreRollNanos()));
        assertArrayEquals(data(9, 1), audioTrack.codecPrivate());
        assertEquals(2500 * NANOS_PER_MILLI, demuxer.getDurationNanos());
        assertPacket(demuxer.readPacket(), "AUDIO -5 0 0 key", data(5, 1));
    }

    @Test
    void addsBytesThatAreStrippedFromEveryFrame() throws IOException {
        byte[] stripping = element(ElementIds.CONTENT_ENCODINGS, element(ElementIds.CONTENT_ENCODING, element(ElementIds.CONTENT_COMPRESSION, number(ElementIds.CONTENT_COMPRESSION_ALGORITHM, 3), element(ElementIds.CONTENT_COMPRESSION_SETTINGS, data(3, 7)))));
        WebmDemuxer demuxer = open(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1", stripping)), cluster(0, simpleBlock(VIDEO, 0, true, data(50, 1))));

        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", join(data(3, 7), data(50, 1)));
    }

    @Test
    void picksTheBestTrackThatCanGetPlayed() throws IOException {
        byte[] notDefault = number(ElementIds.FLAG_DEFAULT, 0);
        byte[] disabled = number(ElementIds.FLAG_ENABLED, 0);
        WebmDemuxer demuxer = open(element(ElementIds.TRACKS, track(1, 1, "V_VP9"), track(2, 1, "V_AV1", notDefault), track(3, 1, "V_AV1", disabled), track(4, 1, "V_AV1"), track(5, 1, "V_AV1"),
                track(6, 2, "A_OPUS"), track(7, 2, "A_VORBIS", disabled), track(8, 2, "A_VORBIS", notDefault)), cluster(0));

        assertEquals(4, demuxer.getVideoTrack().number());
        assertEquals(8, demuxer.getAudioTrack().number());
        assertNull(demuxer.getAudioProblem());
    }

    @ParameterizedTest
    @CsvSource({"V_VP8, VP8", "V_VP9, VP9", "V_MPEG4/ISO/AVC, H.264", "V_MPEGH/ISO/HEVC, H.265", "V_SOMETHING, SOMETHING"})
    void namesTheCodecOfVideosThatCannotGetPlayed(String codecId, String name) {
        assertArrayEquals(new Object[]{name}, assertProblem(Problem.VIDEO_CODEC, element(ElementIds.TRACKS, track(1, 1, codecId))).getDetails());
    }

    @ParameterizedTest
    @CsvSource({"A_OPUS, Opus", "A_AAC/MPEG4/LC, AAC", "A_MPEG/L3, MP3"})
    void playsVideosWithoutTheirSoundIfItsCodecIsNotSupported(String codecId, String name) throws IOException {
        WebmDemuxer demuxer = open(element(ElementIds.TRACKS, track(VIDEO, 1, "V_AV1"), track(AUDIO, 2, codecId)), cluster(0, simpleBlock(AUDIO, 0, true, data(5, 1)), simpleBlock(VIDEO, 0, true, data(5, 2))));

        assertNull(demuxer.getAudioTrack());
        assertEquals(Problem.AUDIO_CODEC, demuxer.getAudioProblem().getProblem());
        assertArrayEquals(new Object[]{name}, demuxer.getAudioProblem().getDetails());
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", data(5, 2));
        assertNull(demuxer.readPacket());
    }

    @Test
    void tellsWhyAFileCannotGetPlayed() {
        byte[] encryption = element(ElementIds.CONTENT_ENCODINGS, element(ElementIds.CONTENT_ENCODING, number(ElementIds.CONTENT_ENCODING_TYPE, 1)));
        assertProblem(Problem.ENCRYPTED, element(ElementIds.TRACKS, track(1, 1, "V_AV1", encryption)));
        assertProblem(Problem.NO_VIDEO_TRACK, element(ElementIds.TRACKS, track(1, 2, "A_VORBIS")));
        assertProblem(Problem.BROKEN_DATA, cluster(0, simpleBlock(1, 0, true, data(5, 1))));
        assertProblem(Problem.BROKEN_DATA, tracks());
        for (byte[] file : List.of(new byte[0], data(500, 1), header("something"), new byte[]{0, 0, 0, 24, 'f', 't', 'y', 'p'})) {
            assertEquals(Problem.NOT_WEBM, assertThrows(VideoFormatException.class, () -> new WebmDemuxer(new ArrayByteSource(file))).getProblem());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void findsTracksBehindTheClusters(boolean seekHead) throws IOException {
        byte[] cluster = unknownSizeElement(ElementIds.CLUSTER, number(ElementIds.TIMESTAMP, 5), simpleBlock(VIDEO, 0, true, data(50, 1)));
        int seekHeadSize = seekHead(ElementIds.TRACKS, 0).length;
        WebmDemuxer demuxer = open(seekHead ? seekHead(ElementIds.TRACKS, seekHeadSize + cluster.length) : new byte[0], cluster, tracks());

        assertPacket(demuxer.readPacket(), "VIDEO 5 0 0 key", data(50, 1));
        assertNull(demuxer.readPacket());
    }

    @Test
    void skipsUnknownElementsAndStopsAtTheNextFile() throws IOException {
        byte[] unknown = element(0x4F4F, data(40, 1));
        byte[] checksum = element(ElementIds.CRC_32, data(4, 1));
        byte[] empty = element(ElementIds.VOID, data(500, 1));
        byte[] cluster = element(ElementIds.CLUSTER, checksum, empty, number(ElementIds.TIMESTAMP, 5), unknown, simpleBlock(VIDEO, 0, true, data(50, 1)), unknown, unknown);
        byte[] segment = element(ElementIds.SEGMENT, checksum, unknown, tracks(), empty, cluster, unknown, cluster(9, simpleBlock(VIDEO, 0, false, data(60, 2))));
        byte[] nextFile = join(header("webm"), element(ElementIds.SEGMENT, tracks(), cluster(5000, simpleBlock(VIDEO, 0, true, data(50, 3)))));
        WebmDemuxer demuxer = new WebmDemuxer(new ArrayByteSource(join(header("webm"), segment, nextFile)));

        assertPacket(demuxer.readPacket(), "VIDEO 5 0 0 key", data(50, 1));
        assertPacket(demuxer.readPacket(), "VIDEO 9 0 0 -", data(60, 2));
        assertNull(demuxer.readPacket());
        assertEquals(9 * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    @Test
    void findsTheDurationIfTheHeaderDoesNotHaveIt() throws IOException {
        byte[] video = cluster(100, simpleBlock(VIDEO, 0, true, data(5, 1)), simpleBlock(VIDEO, 35, false, data(5, 2)));
        byte[] otherTrack = cluster(900, simpleBlock(3, 0, true, data(5, 3)));
        WebmDemuxer demuxer = open(tracks(), video, otherTrack);
        assertEquals(-1, demuxer.getDurationNanos());
        // The last frame is as long as the one before
        assertEquals(170 * NANOS_PER_MILLI, demuxer.findDurationNanos());

        byte[] negativeTime = cluster(0, simpleBlock(VIDEO, -5, true, data(5, 1)), simpleBlock(AUDIO, 10, true, data(5, 2)));
        assertEquals(10 * NANOS_PER_MILLI, open(tracks(), negativeTime).findDurationNanos());
    }

    @ParameterizedTest
    @EnumSource
    void seeksToTheLastKeyFrameBeforeTheTime(Layout layout) throws IOException {
        WebmDemuxer demuxer = new WebmDemuxer(new ArrayByteSource(video(layout)));
        Random random = new Random(1);
        for (int i = 0; i < 100; i++) {
            long time = switch (i) {
                case 0 -> Long.MIN_VALUE;
                case 1 -> Long.MAX_VALUE;
                case 2 -> 0;
                default -> random.nextInt(FRAMES * FRAME_MILLIS) * NANOS_PER_MILLI - ((i % 3 == 0) ? 1 : 0);
            };
            assertSeek(demuxer, time);
        }
        assertEquals((FRAMES * FRAME_MILLIS) * NANOS_PER_MILLI, demuxer.findDurationNanos());
    }

    @Test
    void goesBackToTheVeryStartWithAllAudioPackets() throws IOException {
        WebmDemuxer demuxer = open(tracks(), cluster(0, simpleBlock(AUDIO, 0, true, data(5, 1))), cluster(20, simpleBlock(VIDEO, 0, true, data(5, 2))), cluster(60, simpleBlock(VIDEO, 0, false, data(5, 3))));
        List<String> expected = readAll(demuxer);
        for (long time : new long[]{0, 20, 1000}) {
            assertEquals(20 * NANOS_PER_MILLI, demuxer.seek(time * NANOS_PER_MILLI));
            assertEquals(expected, readAll(demuxer));
        }
    }

    @Test
    void searchesKeyFramesWithoutChangingThePosition() throws IOException {
        WebmDemuxer demuxer = new WebmDemuxer(new ArrayByteSource(video(Layout.CUES_AT_THE_END)));
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", frame(0));
        assertEquals(10_000 * NANOS_PER_MILLI, demuxer.findKeyFrame(10_500 * NANOS_PER_MILLI));
        assertPacket(demuxer.readPacket(), "AUDIO 5 0 0 key", data(30, 0));
    }

    @ParameterizedTest
    @EnumSource
    void playsAndSeeksInUnfinishedDownloads(Layout layout) throws IOException {
        byte[] file = video(layout);
        DownloadSource source = new DownloadSource(file);
        source.downloaded = file.length / 2;
        WebmDemuxer demuxer = new WebmDemuxer(source);
        for (int frame : new int[]{200, 30, 130, 0, 280}) {
            assertSeek(demuxer, frame * FRAME_MILLIS * NANOS_PER_MILLI);
        }
        if (layout == Layout.UNKNOWN_SIZES) assertEquals(-1, demuxer.findDurationNanos());

        demuxer.seek(0);
        assertPacket(demuxer.readPacket(), "VIDEO 0 0 0 key", frame(0));
        // The second half isn't there yet, so the read gets aborted. The position has to stay the same.
        assertThrows(IOException.class, () -> demuxer.seek(500 * FRAME_MILLIS * NANOS_PER_MILLI));
        assertPacket(demuxer.readPacket(), "AUDIO 5 0 0 key", data(30, 0));
        source.downloaded = file.length;
        assertSeek(demuxer, 500 * FRAME_MILLIS * NANOS_PER_MILLI);
    }

    @Test
    void continuesWithTheSamePacketAfterAnAbortedRead() throws IOException {
        byte[] file = smallVideo();
        List<String> expected = readAll(new WebmDemuxer(new ArrayByteSource(file)));
        DownloadSource source = new DownloadSource(file);
        WebmDemuxer demuxer = null;
        List<String> packets = new ArrayList<>();
        while (true) {
            try {
                if (demuxer == null) demuxer = new WebmDemuxer(source);
                WebmPacket packet = demuxer.readPacket();
                if (packet == null) break;
                packets.add(describe(packet));
            } catch (VideoFormatException ex) {
                throw ex;
            } catch (IOException ex) {
                source.downloaded += 7;
            }
        }
        assertEquals(expected, packets);
    }

    @Test
    void goesOnBehindBrokenData() throws IOException {
        byte[] file = video(Layout.CUES_AT_THE_END);
        int clusterSize = (file.length / (FRAMES / FRAMES_PER_CLUSTER));
        List<String> expected = readAll(new WebmDemuxer(new ArrayByteSource(file)));
        byte[] garbage = new byte[clusterSize];
        new Random(5).nextBytes(garbage);
        System.arraycopy(garbage, 0, file, clusterSize * 20, clusterSize);

        List<String> packets = readAll(new WebmDemuxer(new ArrayByteSource(file)));
        assertTrue(packets.size() >= expected.size() - 5 * FRAMES_PER_CLUSTER);
        // Behind the garbage, everything is right again
        assertEquals(expected.subList(expected.size() - 2 * 30 * FRAMES_PER_CLUSTER, expected.size()), packets.subList(packets.size() - 2 * 30 * FRAMES_PER_CLUSTER, packets.size()));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void filesThatAreCutOffJustEndEarlier(boolean knownSize) throws IOException {
        byte[] file = smallVideo();
        List<String> expected = readAll(new WebmDemuxer(new ArrayByteSource(file)));
        int playable = 0;
        for (int size = 0; size < file.length; size++) {
            DownloadSource source = new DownloadSource(Arrays.copyOf(file, size));
            source.downloaded = size;
            source.knownSize = knownSize;
            try {
                WebmDemuxer demuxer = new WebmDemuxer(source);
                List<String> packets = readAll(demuxer);
                assertEquals(expected.subList(0, packets.size()), packets);
                demuxer.seek(100 * NANOS_PER_MILLI);
                demuxer.findDurationNanos();
                playable = packets.size();
            } catch (VideoFormatException ex) {
                assertEquals(0, playable);
            }
        }
        assertTrue(playable >= expected.size() - 1);
    }

    @Test
    void brokenFilesNeverCauseOtherProblems() throws IOException {
        byte[] file = smallVideo();
        Random random = new Random(3);
        for (int i = 0; i < 5000; i++) {
            byte[] broken = file.clone();
            for (int change = random.nextInt(6); change >= 0; change--) {
                broken[random.nextInt(broken.length)] = (byte) (random.nextBoolean() ? random.nextInt(256) : 0xFF >> random.nextInt(9));
            }
            WebmDemuxer demuxer;
            try {
                demuxer = new WebmDemuxer(new ArrayByteSource(broken));
            } catch (VideoFormatException ex) {
                continue;
            }
            assertTrue(readAll(demuxer).size() < 100);
            demuxer.findDurationNanos();
            demuxer.seek(random.nextInt(700) * NANOS_PER_MILLI);
            demuxer.readPacket();
        }
    }

    @ParameterizedTest(name = "{0} bytes of garbage")
    @ValueSource(ints = {0, 2})
    void thousandsOfEmptyClustersDoNotGetReadAgainAndAgain(int garbage) throws IOException {
        byte[][] segment = new byte[20_000][];
        Arrays.fill(segment, join(cluster(0), new byte[garbage]));
        segment[0] = tracks();
        segment[1] = cluster(0, simpleBlock(VIDEO, 0, true, data(5, 1)));
        byte[] file = join(header("webm"), element(ElementIds.SEGMENT, segment));
        AtomicLong reads = new AtomicLong();
        ArrayByteSource data = new ArrayByteSource(file);
        WebmDemuxer demuxer = new WebmDemuxer(new ByteSource() {

            @Override
            public int read(long position, byte @NotNull [] target, int offset, int length) throws IOException {
                if (reads.incrementAndGet() > 100L * segment.length) throw new AssertionError("Too many reads");
                return data.read(position, target, offset, length);
            }

            @Override
            public long size() {
                return data.size();
            }

            @Override
            public void close() {
            }

        });
        assertEquals(1, readAll(demuxer).size());
        assertEquals(0, demuxer.findDurationNanos());
        assertEquals(0, demuxer.findKeyFrame(Long.MAX_VALUE));
    }

    private static void assertSeek(WebmDemuxer demuxer, long time) throws IOException {
        int frame = (int) Math.max(0, Math.min(FRAMES - 1, Math.floorDiv(time, FRAME_MILLIS * NANOS_PER_MILLI))) / KEY_FRAME_DISTANCE * KEY_FRAME_DISTANCE;
        assertEquals(frame * FRAME_MILLIS * NANOS_PER_MILLI, demuxer.seek(time));
        for (int i = frame; i < Math.min(frame + 3, FRAMES); i++) {
            assertPacket(next(demuxer, WebmPacket::isVideo), "VIDEO " + i * FRAME_MILLIS + " 0 0 " + ((i == frame) ? "key" : "-"), frame(i));
        }
    }

    private static WebmPacket next(WebmDemuxer demuxer, Predicate<WebmPacket> condition) throws IOException {
        while (true) {
            WebmPacket packet = demuxer.readPacket();
            if (packet == null || condition.test(packet)) return packet;
        }
    }

    private static void assertPacket(WebmPacket packet, String description, byte[] data) {
        assertNotNull(packet);
        assertEquals(description + " " + Arrays.hashCode(data), describe(packet));
        assertEquals(data.length, packet.size());
    }

    /**
     * Track, timestamp and duration in milliseconds, discard padding in nanoseconds, key frame flag and a hash of the data.
     */
    private static String describe(WebmPacket packet) {
        byte[] data = Arrays.copyOfRange(packet.data(), packet.offset(), packet.offset() + packet.size());
        return packet.track() + " " + packet.timestampNanos() / NANOS_PER_MILLI + " " + packet.durationNanos() / NANOS_PER_MILLI + " " + packet.discardPaddingNanos() + " " + (packet.keyFrame() ? "key" : "-") + " " + Arrays.hashCode(data);
    }

    private static List<String> readAll(WebmDemuxer demuxer) throws IOException {
        List<String> packets = new ArrayList<>();
        for (WebmPacket packet = demuxer.readPacket(); packet != null; packet = demuxer.readPacket()) {
            packets.add(describe(packet));
        }
        return packets;
    }

    private static VideoFormatException assertProblem(Problem problem, byte[]... segment) {
        VideoFormatException exception = assertThrows(VideoFormatException.class, () -> open(segment));
        assertEquals(problem, exception.getProblem());
        return exception;
    }

    private static WebmDemuxer open(byte[]... segment) throws IOException {
        return new WebmDemuxer(new ArrayByteSource(join(header("webm"), element(ElementIds.SEGMENT, segment))));
    }

    /**
     * A video with one element of every kind that matters for playback.
     */
    private static byte[] smallVideo() {
        byte[] group = element(ElementIds.BLOCK_GROUP, element(ElementIds.BLOCK, block(VIDEO, 40, 0, data(60, 2))), number(ElementIds.BLOCK_DURATION, 7), element(ElementIds.REFERENCE_BLOCK, new byte[]{-40}));
        byte[] laced = element(ElementIds.SIMPLE_BLOCK, block(AUDIO, 0, 0x82, join(new byte[]{2, 5, 9}, data(30, 3))));
        byte[] first = cluster(0, simpleBlock(VIDEO, 0, true, data(80, 1)), laced, group, simpleBlock(AUDIO, 60, true, data(20, 4)));
        byte[] second = unknownSizeElement(ElementIds.CLUSTER, number(ElementIds.TIMESTAMP, 300), simpleBlock(VIDEO, 0, true, data(80, 5)), simpleBlock(VIDEO, 40, false, data(200, 6)));
        byte[] third = cluster(600, simpleBlock(VIDEO, 0, true, data(70, 7)), simpleBlock(AUDIO, 5, true, data(25, 8)));
        byte[] start = join(info(650), tracks());
        int clusters = seekHead(ElementIds.CUES, 0).length + start.length;
        byte[] cues = element(ElementIds.CUES, cue(0, VIDEO, clusters), cue(300, VIDEO, clusters + first.length), cue(600, VIDEO, clusters + first.length + second.length));
        byte[] seekHead = seekHead(ElementIds.CUES, clusters + first.length + second.length + third.length);
        return join(header("webm"), element(ElementIds.SEGMENT, seekHead, start, first, second, third, cues));
    }

    /**
     * A video that is large enough for searching in it without cues.
     */
    private static byte[] video(Layout layout) {
        List<byte[]> clusters = new ArrayList<>();
        for (int first = 0; first < FRAMES; first += FRAMES_PER_CLUSTER) {
            byte[][] elements = new byte[1 + 2 * FRAMES_PER_CLUSTER][];
            elements[0] = number(ElementIds.TIMESTAMP, first * FRAME_MILLIS);
            for (int i = 0; i < FRAMES_PER_CLUSTER; i++) {
                elements[1 + i * 2] = simpleBlock(VIDEO, i * FRAME_MILLIS, (first + i) % KEY_FRAME_DISTANCE == 0, frame(first + i));
                elements[2 + i * 2] = simpleBlock(AUDIO, i * FRAME_MILLIS + 5, true, data(30, first + i));
            }
            clusters.add((layout == Layout.UNKNOWN_SIZES) ? unknownSizeElement(ElementIds.CLUSTER, elements) : element(ElementIds.CLUSTER, elements));
        }
        byte[] start = join(info((layout == Layout.UNKNOWN_SIZES) ? 0 : FRAMES * FRAME_MILLIS), tracks());
        long position = seekHead(ElementIds.CUES, 0).length + start.length;
        byte[] allClusters = join(clusters.toArray(byte[][]::new));
        if (layout == Layout.CUES_AT_THE_FRONT) {
            position += cues(layout, clusters, 0).length;
            return join(header("webm"), element(ElementIds.SEGMENT, seekHead(ElementIds.VOID, 0), start, cues(layout, clusters, position), allClusters));
        }
        byte[] seekHead = seekHead(ElementIds.CUES, position + allClusters.length);
        if (layout == Layout.UNKNOWN_SIZES) return join(header("webm"), unknownSizeElement(ElementIds.SEGMENT, seekHead, start, allClusters));
        return join(header("webm"), element(ElementIds.SEGMENT, seekHead, start, allClusters, cues(layout, clusters, position)));
    }

    private static byte[] cues(Layout layout, List<byte[]> clusters, long position) {
        List<byte[]> cues = new ArrayList<>();
        for (int i = 0; i < clusters.size(); i++) {
            int time = i * FRAMES_PER_CLUSTER * FRAME_MILLIS;
            switch (layout) {
                case ONLY_AUDIO_CUES -> cues.add(cue(time, AUDIO, position));
                case FEW_CUES -> {
                    if (i % 30 == 0) cues.add(cue(time, VIDEO, position));
                }
                // Garbage, a cluster that is much too late, and a position behind the end
                case WRONG_CUES -> cues.add(cue(time, VIDEO, (i % 3 == 0) ? position + 13 : (i % 3 == 1) ? position + join(clusters.subList(i, Math.min(i + 20, clusters.size() - 1)).toArray(byte[][]::new)).length : Long.MAX_VALUE - i));
                default -> {
                    if (i * FRAMES_PER_CLUSTER % KEY_FRAME_DISTANCE == 0) cues.add(cue(time, VIDEO, position));
                }
            }
            position += clusters.get(i).length;
        }
        return element(ElementIds.CUES, cues.toArray(byte[][]::new));
    }

    private static byte[] frame(int index) {
        return data(4000, index);
    }

    private enum Layout {

        CUES_AT_THE_FRONT,
        CUES_AT_THE_END,
        ONLY_AUDIO_CUES,
        FEW_CUES,
        WRONG_CUES,
        UNKNOWN_SIZES

    }

    /**
     * Contains only the start of a file. Reads behind it fail like a waiting read that another thread aborts.
     */
    private static final class DownloadSource implements ByteSource {

        private final byte[] data;
        private int downloaded;
        private boolean knownSize = true;

        private DownloadSource(byte[] data) {
            this.data = data;
        }

        @Override
        public int read(long position, byte[] target, int offset, int length) throws IOException {
            if (position >= this.data.length) return -1;
            if (position >= this.downloaded) throw new IOException("aborted");
            int count = (int) Math.min(length, this.downloaded - position);
            System.arraycopy(this.data, (int) position, target, offset, count);
            return count;
        }

        @Override
        public long size() {
            return this.knownSize ? this.data.length : -1;
        }

        @Override
        public long available(long position) {
            return Math.max(0, this.downloaded - position);
        }

        @Override
        public void close() {
        }

    }

}
