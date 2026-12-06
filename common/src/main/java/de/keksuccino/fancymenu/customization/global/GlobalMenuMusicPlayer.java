package de.keksuccino.fancymenu.customization.global;

import de.keksuccino.fancymenu.util.resource.ResourceSupplier;
import de.keksuccino.fancymenu.util.resource.resources.audio.IAudio;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntBinaryOperator;

/**
 * Plays the global custom menu music tracks in random order, with a random pause after every track.<br>
 * Tracks only start once their audio is ready, because audios load in the background and OpenAL stops a source right away
 * when it gets played before its audio data got attached.
 */
final class GlobalMenuMusicPlayer {

    private static final Logger LOGGER = LogManager.getLogger();

    static final int MIN_DELAY_TICKS = 20;
    static final int MAX_DELAY_TICKS = 600;
    static final int START_DELAY_TICKS = 100;

    @NotNull
    private final Function<String, ResourceSupplier<IAudio>> supplierFactory;
    @NotNull
    private final IntBinaryOperator randomInRange;
    private int delayTicks = START_DELAY_TICKS;
    private int lastTrackIndex = -1;
    @Nullable
    private String currentTrackSource;
    @Nullable
    private ResourceSupplier<IAudio> currentTrack;
    @Nullable
    private IAudio currentAudio;
    private boolean currentTrackStarted = false;

    GlobalMenuMusicPlayer() {
        this(ResourceSupplier::audio, newRandomInRange());
    }

    /**
     * @param supplierFactory Makes the audio supplier of a track source.
     * @param randomInRange Gives a random number between the given minimum and maximum, both inclusive.
     */
    GlobalMenuMusicPlayer(@NotNull Function<String, ResourceSupplier<IAudio>> supplierFactory, @NotNull IntBinaryOperator randomInRange) {
        this.supplierFactory = Objects.requireNonNull(supplierFactory);
        this.randomInRange = Objects.requireNonNull(randomInRange);
    }

    /**
     * Gets called on every client tick while the menu music should play.
     *
     * @param tracks The sources of all tracks.
     */
    void tick(@NotNull List<String> tracks) {
        if (this.currentTrack != null) {
            this.tickCurrentTrack();
            return;
        }
        if (this.delayTicks > 0) {
            this.delayTicks--;
            return;
        }
        this.startNextTrack(tracks);
    }

    /**
     * Stops the current track, so the next one starts after the start delay.
     */
    void stop() {
        this.releaseCurrentTrack();
        this.delayTicks = START_DELAY_TICKS;
    }

    void resetAfterSoundEngineReload() {
        this.stop();
        this.lastTrackIndex = -1;
    }

    private void startNextTrack(@NotNull List<String> tracks) {
        if (tracks.isEmpty()) return;
        int index = this.pickNextTrackIndex(tracks.size());
        this.lastTrackIndex = index;
        this.currentTrackSource = tracks.get(index);
        this.currentTrack = this.supplierFactory.apply(this.currentTrackSource);
        this.currentAudio = null;
        this.currentTrackStarted = false;
        // Plays tracks whose audio got loaded before right away
        this.tickCurrentTrack();
    }

    private void tickCurrentTrack() {
        ResourceSupplier<IAudio> track = Objects.requireNonNull(this.currentTrack);
        if (this.currentTrackStarted) {
            IAudio audio = this.currentAudio;
            // Tracks also end when their audio got closed, like when audio resources get released
            if ((audio == null) || !audio.isReady() || (!audio.isPlaying() && !audio.isPaused())) {
                this.finishCurrentTrack();
            }
            return;
        }
        IAudio previousAudio = this.currentAudio;
        // Gets the audio from the supplier on every tick, because an audio whose loading failed for a retryable reason closes itself
        // once it can load again, and the supplier then gives a new audio
        IAudio audio = track.get();
        this.currentAudio = audio;
        if (audio == null) {
            this.skipCurrentTrack();
            return;
        }
        if (audio.isReady()) {
            audio.setSoundChannel(SoundSource.MUSIC);
            audio.play();
            this.currentTrackStarted = true;
            return;
        }
        if (audio.isLoadingFailed()) {
            // Retryable failures happen while OpenAL is not ready yet, like while the game still loads, or while it reloads, so the track
            // waits for OpenAL instead of getting skipped. A new audio that failed right when the supplier made it failed while OpenAL
            // was ready already, so waiting for it would only make a new audio on every tick.
            boolean failedAgainAfterRetry = (previousAudio != null) && (audio != previousAudio);
            if (!audio.isLoadingFailureRetryable() || failedAgainAfterRetry) {
                this.skipCurrentTrack();
            }
        }
    }

    private void skipCurrentTrack() {
        LOGGER.warn("[FANCYMENU] Failed to load custom menu music track: {}", this.currentTrackSource);
        this.finishCurrentTrack();
    }

    private void finishCurrentTrack() {
        this.releaseCurrentTrack();
        this.delayTicks = this.randomInRange.applyAsInt(MIN_DELAY_TICKS, MAX_DELAY_TICKS);
    }

    private void releaseCurrentTrack() {
        IAudio audio = this.currentAudio;
        // Audios are shared with everything else that uses the same source, so only audios that got played here get stopped
        if ((audio != null) && this.currentTrackStarted) {
            audio.stop();
        }
        this.currentTrackSource = null;
        this.currentTrack = null;
        this.currentAudio = null;
        this.currentTrackStarted = false;
    }

    private int pickNextTrackIndex(int size) {
        if (size <= 1) return 0;
        int index = this.randomInRange.applyAsInt(0, size - 1);
        if (index == this.lastTrackIndex) {
            index = (index + 1) % size;
        }
        return index;
    }

    @NotNull
    private static IntBinaryOperator newRandomInRange() {
        RandomSource random = RandomSource.create();
        return (min, max) -> Mth.nextInt(random, min, max);
    }

}
