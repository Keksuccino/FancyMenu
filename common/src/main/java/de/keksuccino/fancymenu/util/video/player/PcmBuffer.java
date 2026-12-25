package de.keksuccino.fancymenu.util.video.player;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * A ring buffer for decoded audio that knows at which time every sample has to get played. One frame has one sample for every channel. Times are microseconds.<br>
 * Not thread-safe.
 */
final class PcmBuffer {

    private final int sampleRate;
    private final int channels;
    private final int capacity;
    private final short[] samples;
    /** Time of frame number 0. */
    private long startTime;
    /** Number of the next frame that gets read. */
    private long readFrame;
    /** Number of the next frame that gets written. */
    private long writeFrame;

    PcmBuffer(int sampleRate, int channels, int capacity) {
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.capacity = capacity;
        this.samples = new short[capacity * channels];
    }

    /**
     * Empties the buffer. The next written frame gets played at the given time.
     */
    void reset(long startTime) {
        this.startTime = startTime;
        this.readFrame = 0L;
        this.writeFrame = 0L;
    }

    int getSampleRate() {
        return this.sampleRate;
    }

    int getChannels() {
        return this.channels;
    }

    int getSize() {
        return (int) (this.writeFrame - this.readFrame);
    }

    int getFree() {
        return this.capacity - this.getSize();
    }

    /**
     * Number of the frame that gets played at the time. Frames before the start of the buffer are negative.
     */
    long getFrame(long time) {
        return this.getFrameCount(time - this.startTime);
    }

    long getFrameCount(long duration) {
        return Math.round(duration * (double) this.sampleRate / 1_000_000.0D);
    }

    long getTime(long frame) {
        return this.startTime + Math.round(frame * 1_000_000.0D / this.sampleRate);
    }

    long getReadFrame() {
        return this.readFrame;
    }

    long getWriteFrame() {
        return this.writeFrame;
    }

    long getEndTime() {
        return this.getTime(this.writeFrame);
    }

    /**
     * Writes as many frames as there is space for.
     *
     * @return How many frames got written.
     */
    int write(short @NotNull [] source, int sourceFrame, int frames) {
        int count = Math.min(frames, this.getFree());
        int start = (int) (this.writeFrame % this.capacity);
        int first = Math.min(count, this.capacity - start);
        System.arraycopy(source, sourceFrame * this.channels, this.samples, start * this.channels, first * this.channels);
        System.arraycopy(source, (sourceFrame + first) * this.channels, this.samples, 0, (count - first) * this.channels);
        this.writeFrame += count;
        return count;
    }

    int writeSilence(long frames) {
        int count = (int) Math.min(frames, this.getFree());
        int start = (int) (this.writeFrame % this.capacity);
        int first = Math.min(count, this.capacity - start);
        Arrays.fill(this.samples, start * this.channels, (start + first) * this.channels, (short) 0);
        Arrays.fill(this.samples, 0, (count - first) * this.channels, (short) 0);
        this.writeFrame += count;
        return count;
    }

    /**
     * @return How many frames got read.
     */
    int read(short @NotNull [] target, int targetFrame, int frames) {
        int count = Math.min(frames, this.getSize());
        int start = (int) (this.readFrame % this.capacity);
        int first = Math.min(count, this.capacity - start);
        System.arraycopy(this.samples, start * this.channels, target, targetFrame * this.channels, first * this.channels);
        System.arraycopy(this.samples, 0, target, (targetFrame + first) * this.channels, (count - first) * this.channels);
        this.readFrame += count;
        return count;
    }

    /**
     * Throws all frames away that should get played before the time.
     */
    void skipTo(long time) {
        this.readFrame = Math.max(this.readFrame, Math.min(this.writeFrame, this.getFrame(time)));
    }

    /**
     * Throws all frames away that should get played at the time or later, as long as they didn't get read yet.
     */
    void cutAt(long time) {
        this.writeFrame = Math.min(this.writeFrame, Math.max(this.readFrame, this.getFrame(time)));
    }

}
