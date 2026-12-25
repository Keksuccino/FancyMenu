package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.SOFTSourceLatency;
import java.util.Arrays;
import java.util.function.DoubleSupplier;

/**
 * Plays audio with a streaming source in the OpenAL context of Minecraft. See {@link OpenAlContext} for when it's allowed to use OpenAL.<br>
 * OpenAL remembers errors until somebody asks for them, and Minecraft would think that they belong to its own sounds. So every method that could cause one reads it.
 */
final class OpenAlAudioOutput implements AudioOutput {

    private static final int BUFFERS = 12;
    /** Every buffer has 25 milliseconds. */
    private static final int BUFFERS_PER_SECOND = 40;
    private static final long RETRY_NANOS = 1_000_000_000L;

    private final DoubleSupplier volume;
    private long context;
    /** 0 if there is none. */
    private int source;
    private final int[] buffers = new int[BUFFERS];
    private final int[] freeBuffers = new int[BUFFERS];
    private int freeBufferCount;
    /** Sizes of the queued buffers in the order they get played. */
    private final int[] queuedSizes = new int[BUFFERS];
    private int firstQueued;
    private int sampleRate;
    private int channels;
    private boolean reportsLatency;
    private final long[] offsetAndLatency = new long[2];
    private long queuedFrames;
    /** Frames of the buffers that got played and removed from the queue. */
    private long removedFrames;
    private float gain;
    private float pitch;
    private boolean failed;
    private long failedAtNanos;

    /**
     * @param volume The volume everything together should have, 0 to 1.
     */
    OpenAlAudioOutput(@NotNull DoubleSupplier volume) {
        this.volume = volume;
    }

    @Override
    @NotNull
    public Status prepare(int sampleRate, int channels) {
        long current = OpenAlContext.getCurrent();
        boolean usable = (current != 0L) && OpenAlContext.isDeviceConnected(current);
        if ((this.source != 0) && usable && (current == this.context) && (sampleRate == this.sampleRate) && (channels == this.channels)) {
            this.removePlayedBuffers();
            if (this.source != 0) return Status.READY;
        }
        this.release();
        if (!usable || (this.failed && ((System.nanoTime() - this.failedAtNanos) < RETRY_NANOS))) return Status.UNAVAILABLE;
        this.failed = !this.create(current, sampleRate, channels);
        if (!this.failed) return Status.RECREATED;
        this.failedAtNanos = System.nanoTime();
        return Status.UNAVAILABLE;
    }

    private boolean create(long context, int sampleRate, int channels) {
        // Whatever failed before has nothing to do with this
        AL10.alGetError();
        int source = AL10.alGenSources();
        if ((AL10.alGetError() != AL10.AL_NO_ERROR) || (source == 0)) return false;
        AL10.alGenBuffers(this.buffers);
        if (AL10.alGetError() != AL10.AL_NO_ERROR) {
            AL10.alDeleteSources(source);
            AL10.alGetError();
            return false;
        }
        this.context = context;
        this.source = source;
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.reportsLatency = AL.getCapabilities().AL_SOFT_source_latency;
        this.gain = 1.0F;
        this.pitch = 1.0F;
        // The source moves together with the listener, so its volume never depends on where the player is
        AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
        AL10.alSource3f(source, AL10.AL_POSITION, 0.0F, 0.0F, 0.0F);
        AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0.0F);
        this.resetQueue();
        return !this.checkLost();
    }

    private void resetQueue() {
        System.arraycopy(this.buffers, 0, this.freeBuffers, 0, BUFFERS);
        this.freeBufferCount = BUFFERS;
        this.firstQueued = 0;
        this.queuedFrames = 0L;
        this.removedFrames = 0L;
    }

    /**
     * Clears the OpenAL error and forgets the source if it's gone.
     */
    private boolean checkLost() {
        // In older versions of OpenAL Soft, the error can also come from a sound of Minecraft on another thread, so it alone doesn't tell anything
        if ((AL10.alGetError() == AL10.AL_NO_ERROR) || AL10.alIsSource(this.source)) return false;
        AL10.alGetError();
        this.source = 0;
        return true;
    }

    private void removePlayedBuffers() {
        int played = Math.min(AL10.alGetSourcei(this.source, AL10.AL_BUFFERS_PROCESSED), BUFFERS - this.freeBufferCount);
        for (int i = 0; i < played; i++) {
            this.freeBuffers[this.freeBufferCount++] = AL10.alSourceUnqueueBuffers(this.source);
            this.removedFrames += this.queuedSizes[this.firstQueued];
            this.firstQueued = (this.firstQueued + 1) % BUFFERS;
        }
        this.checkLost();
    }

    @Override
    public int getBufferFrames() {
        return this.sampleRate / BUFFERS_PER_SECOND;
    }

    @Override
    public int getFreeBuffers() {
        return (this.source != 0) ? this.freeBufferCount : 0;
    }

    @Override
    public void queue(short @NotNull [] samples, int frames) {
        if ((this.source == 0) || (this.freeBufferCount == 0)) return;
        int count = frames * this.channels;
        int buffer = this.freeBuffers[--this.freeBufferCount];
        AL10.alBufferData(buffer, (this.channels == 1) ? AL10.AL_FORMAT_MONO16 : AL10.AL_FORMAT_STEREO16, (count == samples.length) ? samples : Arrays.copyOf(samples, count), this.sampleRate);
        AL10.alSourceQueueBuffers(this.source, buffer);
        this.queuedSizes[((this.firstQueued + BUFFERS) - this.freeBufferCount - 1) % BUFFERS] = frames;
        this.queuedFrames += frames;
        this.checkLost();
    }

    @Override
    public void play() {
        if (this.source == 0) return;
        // Don't remove played buffers here: if the source ran out of buffers and stopped, OpenAL says that the ones that got queued since then are played already too
        if ((this.freeBufferCount == BUFFERS) || (this.getSourceState() == AL10.AL_PLAYING)) return;
        AL10.alSourcePlay(this.source);
        this.checkLost();
    }

    @Override
    public void pause() {
        if (this.source == 0) return;
        AL10.alSourcePause(this.source);
        this.checkLost();
    }

    @Override
    public void flush() {
        if ((this.source == 0) || (this.queuedFrames == 0L)) return;
        // Not just a stop, because everything that gets queued to a stopped source counts as played
        AL10.alSourceRewind(this.source);
        // Removes all buffers at once
        AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
        this.resetQueue();
        this.checkLost();
    }

    private int getSourceState() {
        return AL10.alGetSourcei(this.source, AL10.AL_SOURCE_STATE);
    }

    @Override
    public long getPlayedFrames() {
        if ((this.source == 0) || (this.queuedFrames == 0L)) return 0L;
        if (this.getSourceState() == AL10.AL_STOPPED) return this.queuedFrames;
        long offset;
        long latencyNanos = 0L;
        if (this.reportsLatency) {
            SOFTSourceLatency.alGetSourcei64vSOFT(this.source, SOFTSourceLatency.AL_SAMPLE_OFFSET_LATENCY_SOFT, this.offsetAndLatency);
            // The upper half is the number of samples, the lower half are fractions
            offset = this.offsetAndLatency[0] >> 32;
            latencyNanos = this.offsetAndLatency[1];
        } else {
            offset = AL10.alGetSourcei(this.source, AL11.AL_SAMPLE_OFFSET);
        }
        this.checkLost();
        long latency = (long) ((latencyNanos * (double) this.pitch * this.sampleRate) / 1_000_000_000.0D);
        return Math.max(0L, (this.removedFrames + offset) - latency);
    }

    @Override
    public boolean isDry() {
        return (this.source != 0) && (this.queuedFrames > 0L) && (this.getSourceState() == AL10.AL_STOPPED);
    }

    @Override
    public void updateVolume() {
        if (this.source == 0) return;
        // Some Minecraft versions apply the master volume to the listener, so to everything that plays in the context, and others to every single sound. Taking it out here
        // makes the volume right in both cases
        float listenerGain = AL10.alGetListenerf(AL10.AL_GAIN);
        float gain = (listenerGain > 0.0F) ? (float) Math.max(0.0D, Math.min(1.0D, this.volume.getAsDouble() / listenerGain)) : 0.0F;
        if (gain == this.gain) return;
        AL10.alSourcef(this.source, AL10.AL_GAIN, gain);
        this.gain = gain;
        this.checkLost();
    }

    @Override
    public void setSpeed(float speed) {
        if ((this.source == 0) || (speed == this.pitch)) return;
        AL10.alSourcef(this.source, AL10.AL_PITCH, speed);
        this.pitch = speed;
        this.checkLost();
    }

    @Override
    public void release() {
        if ((this.source != 0) && OpenAlContext.isAlive(this.context)) {
            AL10.alSourceStop(this.source);
            AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
            AL10.alDeleteSources(this.source);
            AL10.alDeleteBuffers(this.buffers);
            AL10.alGetError();
        }
        this.source = 0;
        this.context = 0L;
        this.queuedFrames = 0L;
        this.removedFrames = 0L;
    }

}
