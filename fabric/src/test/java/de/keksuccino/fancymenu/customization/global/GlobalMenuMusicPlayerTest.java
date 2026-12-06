package de.keksuccino.fancymenu.customization.global;

import de.keksuccino.fancymenu.util.file.type.FileMediaType;
import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GlobalMenuMusicPlayerTest {

    private static final String TRACK_A = "config/fancymenu/assets/track_a.wav";
    private static final String TRACK_B = "config/fancymenu/assets/track_b.ogg";
    /** The tick on which the first track gets picked. */
    private static final int FIRST_PICK_TICK = GlobalMenuMusicPlayer.START_DELAY_TICKS + 1;

    @Test
    void firstTrackStartsRightAfterTheStartDelay() {
        TestAudio audio = TestAudio.ready();
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, new TestAudioSupplier(audio)));

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK - 1);
        assertEquals(List.of(), audio.operations);

        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of("play"), audio.operations);
        assertEquals(SoundSource.MUSIC, audio.playedSoundChannel);
    }

    @Test
    void trackWaitsForItsBackgroundLoadInsteadOfGettingPlayedTooEarly() {
        TestAudio audio = new TestAudio();
        TestAudioSupplier supplier = new TestAudioSupplier(audio);
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK + 40);
        // OpenAL stops a source that gets played before its audio data got attached, which would end the track before it started
        assertEquals(List.of(), audio.operations);

        audio.ready = true;
        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of("play"), audio.operations);

        // A playing track is not finished, so it never gets replaced or played again while it plays
        player.tick(List.of(TRACK_A), GlobalMenuMusicPlayer.MAX_DELAY_TICKS * 2);
        assertEquals(List.of("play"), audio.operations);
        assertEquals(List.of(TRACK_A), player.requestedSources);
    }

    @Test
    void retryableLoadingFailureWaitsForOpenAlInsteadOfSkippingTheTrack() {
        TestAudio notReadyAudio = TestAudio.failed(true);
        TestAudioSupplier supplier = new TestAudioSupplier(notReadyAudio);
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));

        // OpenAL is not ready for a long time, like while the game still loads
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK + GlobalMenuMusicPlayer.MAX_DELAY_TICKS * 2);
        assertEquals(List.of(TRACK_A), player.requestedSources);
        assertEquals(List.of(), notReadyAudio.operations);

        // Once OpenAL is ready, the failed audio closes itself and the supplier gives a new one, which loads in the background
        TestAudio replacement = new TestAudio();
        notReadyAudio.closed = true;
        supplier.audio = replacement;
        player.tick(List.of(TRACK_A), 1);
        replacement.ready = true;
        player.tick(List.of(TRACK_A), 1);

        assertEquals(List.of("play"), replacement.operations);
        assertEquals(List.of(), notReadyAudio.operations);
        assertEquals(List.of(TRACK_A), player.requestedSources);
    }

    @Test
    void retryableLoadingFailureFetchesTheAudioFromItsSupplierOnEveryTick() {
        TestAudioSupplier supplier = new TestAudioSupplier(TestAudio.failed(true));
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);
        int callsAfterPick = supplier.getCalls;
        player.tick(List.of(TRACK_A), 5);

        assertEquals(callsAfterPick + 5, supplier.getCalls);
    }

    @Test
    void replacementAudioThatFailsRightAwaySkipsTheTrackInsteadOfReloadingItOnEveryTick() {
        TestAudio notReadyAudio = TestAudio.failed(true);
        TestAudioSupplier supplier = new TestAudioSupplier(notReadyAudio);
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        // OpenAL is ready, but the new audio still can't get a source
        notReadyAudio.closed = true;
        supplier.audio = TestAudio.failed(true);
        player.tick(List.of(TRACK_A), 1);
        int callsAfterSkip = supplier.getCalls;

        player.tick(List.of(TRACK_A), GlobalMenuMusicPlayer.MIN_DELAY_TICKS);
        assertEquals(callsAfterSkip, supplier.getCalls);
        assertEquals(List.of(TRACK_A), player.requestedSources);

        // The skipped track only gets picked again after the random pause
        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of(TRACK_A, TRACK_A), player.requestedSources);
    }

    @Test
    void permanentLoadingFailureSkipsTheTrackWithARandomPause() {
        TestAudio brokenAudio = TestAudio.failed(false);
        TestAudio workingAudio = TestAudio.ready();
        Map<String, TestAudioSupplier> suppliers = new HashMap<>();
        suppliers.put(TRACK_A, new TestAudioSupplier(brokenAudio));
        suppliers.put(TRACK_B, new TestAudioSupplier(workingAudio));
        TestPlayer player = new TestPlayer(suppliers);

        player.tick(List.of(TRACK_A, TRACK_B), FIRST_PICK_TICK + GlobalMenuMusicPlayer.MIN_DELAY_TICKS);
        assertEquals(List.of(TRACK_A), player.requestedSources);
        assertEquals(List.of(), workingAudio.operations);

        player.tick(List.of(TRACK_A, TRACK_B), 1);
        assertEquals(List.of(TRACK_A, TRACK_B), player.requestedSources);
        assertEquals(List.of("play"), workingAudio.operations);
        assertEquals(List.of(), brokenAudio.operations);
    }

    @Test
    void missingAudioSkipsTheTrackWithARandomPause() {
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, new TestAudioSupplier(null)));

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK + GlobalMenuMusicPlayer.MIN_DELAY_TICKS);
        assertEquals(List.of(TRACK_A), player.requestedSources);

        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of(TRACK_A, TRACK_A), player.requestedSources);
    }

    @Test
    void finishedTrackStartsTheNextOneAfterARandomPause() {
        TestAudio firstAudio = TestAudio.ready();
        TestAudio secondAudio = TestAudio.ready();
        Map<String, TestAudioSupplier> suppliers = new HashMap<>();
        suppliers.put(TRACK_A, new TestAudioSupplier(firstAudio));
        suppliers.put(TRACK_B, new TestAudioSupplier(secondAudio));
        TestPlayer player = new TestPlayer(suppliers);
        player.tick(List.of(TRACK_A, TRACK_B), FIRST_PICK_TICK);
        assertEquals(List.of("play"), firstAudio.operations);

        firstAudio.playing = false;
        player.tick(List.of(TRACK_A, TRACK_B), 1 + GlobalMenuMusicPlayer.MIN_DELAY_TICKS);
        assertEquals(List.of(), secondAudio.operations);

        player.tick(List.of(TRACK_A, TRACK_B), 1);
        // The track that played last never gets picked twice in a row
        assertEquals(List.of(TRACK_A, TRACK_B), player.requestedSources);
        assertEquals(List.of("play"), secondAudio.operations);
    }

    @Test
    void pausedTrackIsNotFinished() {
        TestAudio audio = TestAudio.ready();
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, new TestAudioSupplier(audio)));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        audio.playing = false;
        audio.paused = true;
        player.tick(List.of(TRACK_A), GlobalMenuMusicPlayer.MAX_DELAY_TICKS * 2);

        assertEquals(List.of("play"), audio.operations);
        assertEquals(List.of(TRACK_A), player.requestedSources);
    }

    @Test
    void closedAudioEndsTheStartedTrack() {
        TestAudio audio = TestAudio.ready();
        TestAudioSupplier supplier = new TestAudioSupplier(audio);
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        audio.ready = false;
        audio.closed = true;
        supplier.audio = TestAudio.ready();
        player.tick(List.of(TRACK_A), 1 + GlobalMenuMusicPlayer.MIN_DELAY_TICKS + 1);

        assertEquals(List.of(TRACK_A, TRACK_A), player.requestedSources);
    }

    @Test
    void stopStopsStartedTracksAndRestartsTheStartDelay() {
        TestAudio audio = TestAudio.ready();
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, new TestAudioSupplier(audio)));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        player.player.stop();
        assertEquals(List.of("play", "stop"), audio.operations);

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK - 1);
        assertEquals(List.of(TRACK_A), player.requestedSources);
        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of(TRACK_A, TRACK_A), player.requestedSources);
        assertEquals(List.of("play", "stop", "play"), audio.operations);
    }

    @Test
    void stopLeavesAudiosAloneThatNeverGotPlayed() {
        // Audios are shared with everything else that uses the same source, like audio elements
        TestAudio loadingAudio = new TestAudio();
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, new TestAudioSupplier(loadingAudio)));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        player.player.stop();
        player.player.resetAfterSoundEngineReload();

        assertEquals(List.of(), loadingAudio.operations);
    }

    @Test
    void soundEngineReloadDropsTheWaitingTrackAndRestartsTheStartDelay() {
        TestAudioSupplier supplier = new TestAudioSupplier(TestAudio.failed(true));
        TestPlayer player = new TestPlayer(Map.of(TRACK_A, supplier));
        player.tick(List.of(TRACK_A), FIRST_PICK_TICK);

        player.player.resetAfterSoundEngineReload();
        TestAudio reloadedAudio = TestAudio.ready();
        supplier.audio = reloadedAudio;

        player.tick(List.of(TRACK_A), FIRST_PICK_TICK - 1);
        assertEquals(List.of(), reloadedAudio.operations);
        player.tick(List.of(TRACK_A), 1);
        assertEquals(List.of("play"), reloadedAudio.operations);
        assertEquals(List.of(TRACK_A, TRACK_A), player.requestedSources);
    }

    private static final class TestPlayer {

        private final List<String> requestedSources = new ArrayList<>();
        private final GlobalMenuMusicPlayer player;

        private TestPlayer(@NotNull Map<String, TestAudioSupplier> suppliers) {
            // Always takes the minimum, so random pauses are as short as possible and track picks are predictable
            this.player = new GlobalMenuMusicPlayer(source -> {
                this.requestedSources.add(source);
                return suppliers.get(source);
            }, (min, max) -> min);
        }

        private void tick(@NotNull List<String> tracks, int ticks) {
            for (int i = 0; i < ticks; i++) {
                this.player.tick(tracks);
            }
        }

    }

    private static final class TestAudioSupplier extends ResourceSupplier<IAudio> {

        @Nullable
        private IAudio audio;
        private int getCalls;

        private TestAudioSupplier(@Nullable IAudio audio) {
            super(IAudio.class, FileMediaType.AUDIO, "test.ogg");
            this.audio = audio;
        }

        @Override
        public @Nullable IAudio get() {
            this.getCalls++;
            return this.audio;
        }

    }

    private static final class TestAudio implements IAudio {

        private final List<String> operations = new ArrayList<>();
        private boolean ready;
        private boolean loadingFailed;
        private boolean retryableFailure;
        private boolean closed;
        private boolean playing;
        private boolean paused;
        private float volume = 1.0F;
        @NotNull
        private SoundSource soundChannel = SoundSource.MASTER;
        @Nullable
        private SoundSource playedSoundChannel;

        @NotNull
        private static TestAudio ready() {
            TestAudio audio = new TestAudio();
            audio.ready = true;
            return audio;
        }

        @NotNull
        private static TestAudio failed(boolean retryable) {
            TestAudio audio = new TestAudio();
            audio.loadingFailed = true;
            audio.retryableFailure = retryable;
            return audio;
        }

        @Override
        public boolean isLoadingFailureRetryable() {
            return this.retryableFailure;
        }

        @Override
        public void play() {
            this.operations.add("play");
            this.playedSoundChannel = this.soundChannel;
            this.playing = true;
            this.paused = false;
        }

        @Override
        public boolean isPlaying() {
            return this.playing;
        }

        @Override
        public void pause() {
            this.operations.add("pause");
            this.playing = false;
            this.paused = true;
        }

        @Override
        public boolean isPaused() {
            return this.paused;
        }

        @Override
        public void stop() {
            this.operations.add("stop");
            this.playing = false;
            this.paused = false;
        }

        @Override
        public void setVolume(float volume) {
            this.volume = volume;
        }

        @Override
        public float getVolume() {
            return this.volume;
        }

        @Override
        public void setSoundChannel(@NotNull SoundSource channel) {
            this.soundChannel = channel;
        }

        @Override
        public @NotNull SoundSource getSoundChannel() {
            return this.soundChannel;
        }

        @Override
        public float getDuration() {
            return 0.0F;
        }

        @Override
        public float getPlayTime() {
            return 0.0F;
        }

        @Override
        public @Nullable InputStream open() {
            return null;
        }

        @Override
        public boolean isReady() {
            return this.ready;
        }

        @Override
        public boolean isLoadingCompleted() {
            return this.ready;
        }

        @Override
        public boolean isLoadingFailed() {
            return this.loadingFailed;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        @Override
        public boolean isClosed() {
            return this.closed;
        }

    }

}
