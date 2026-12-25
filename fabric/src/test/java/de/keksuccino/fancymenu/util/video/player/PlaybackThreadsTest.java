package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs players with their real threads while several other threads control them at the same time. Nothing can be heard, because the sound card is a fake.
 */
class PlaybackThreadsTest {

    private static final int PLAYERS = 6;
    private static final long TEST_NANOS = 1_200_000_000L;

    @Test
    void controllingPlayersFromManyThreadsNeverBreaksThem() throws Exception {
        AtomicReference<Throwable> problem = new AtomicReference<>();
        List<Player> players = new ArrayList<>();
        for (int i = 0; i < PLAYERS; i++) players.add(new Player(i, problem));
        List<Thread> threads = new ArrayList<>();
        for (Player player : players) threads.add(start(problem, player.engine.getWorker()::run));
        ExecutorService control = Executors.newCachedThreadPool();
        long end = System.nanoTime() + TEST_NANOS;
        for (int i = 0; i < 4; i++) {
            Random random = new Random(i);
            control.execute(() -> run(problem, () -> {
                while ((System.nanoTime() - end) < 0L) {
                    control(players.get(random.nextInt(PLAYERS)).engine, random);
                }
            }));
        }
        // The render thread also runs the listeners, like the game does
        control.execute(() -> run(problem, () -> {
            while ((System.nanoTime() - end) < 0L) {
                for (Player player : players) player.render();
                Thread.yield();
            }
        }));
        // Some players get closed while everything else goes on
        control.execute(() -> run(problem, () -> {
            for (int i = 0; i < (PLAYERS / 2); i++) {
                while ((System.nanoTime() - end) < (-TEST_NANOS / (i + 2))) Thread.yield();
                players.get(i).engine.close();
            }
        }));
        control.shutdown();
        assertTrue(control.awaitTermination(20, TimeUnit.SECONDS));
        for (Player player : players) player.engine.close();
        for (Thread thread : threads) {
            thread.join(10_000L);
            assertFalse(thread.isAlive(), "The worker thread didn't end");
        }
        // The audio thread frees its outputs on its own a moment later, this makes sure it's not in the middle of it
        AudioThread.INSTANCE.releaseOutputs();
        if (problem.get() != null) throw new AssertionError(problem.get());
        for (Player player : players) {
            assertNull(player.engine.getError());
            assertEquals(0, player.media.openDecoders);
            assertEquals(0, player.media.openReaders);
            assertFalse(player.media.hasLeakedPictures());
            assertTrue(player.closed);
            assertTrue(player.shown > 0);
        }
    }

    private static void control(@NotNull PlaybackEngine engine, @NotNull Random random) {
        switch (random.nextInt(12)) {
            case 0, 1, 2 -> engine.play();
            case 3 -> engine.pause();
            case 4 -> engine.stop();
            case 5 -> engine.seek(random.nextLong(3_000_000L), true);
            case 6 -> engine.seek(random.nextLong(3_000_000L), false);
            case 7 -> engine.stepForward();
            case 8 -> engine.setLoop(random.nextBoolean());
            case 9 -> engine.setSpeed(0.25D + (random.nextDouble() * 1.75D));
            case 10 -> AudioThread.INSTANCE.releaseOutputs();
            default -> {
                long time = engine.getTime();
                if ((time < 0L) || (time > 3_100_000L)) throw new AssertionError("The time is " + time);
            }
        }
        // Gives the player some time to really start with something in between
        long until = System.nanoTime() + random.nextInt(3_000_000);
        while ((System.nanoTime() - until) < 0L) Thread.yield();
    }

    @NotNull
    private static Thread start(@NotNull AtomicReference<Throwable> problem, @NotNull Runnable task) {
        Thread thread = new Thread(() -> run(problem, task));
        thread.setDaemon(true);
        thread.start();
        return thread;
    }

    private static void run(@NotNull AtomicReference<Throwable> problem, @NotNull Runnable task) {
        try {
            task.run();
        } catch (Throwable ex) {
            problem.compareAndSet(null, ex);
        }
    }

    private static final class Player implements PlaybackEngine.Listener, PictureSink {

        private final FakeMedia media;
        private final PlaybackEngine engine;
        private final ConcurrentLinkedQueue<Runnable> events = new ConcurrentLinkedQueue<>();
        private final AtomicReference<Throwable> problem;
        private VideoPlayerState state = VideoPlayerState.LOADING;
        private volatile long stagedTime = -1L;
        private volatile int shown;
        private volatile boolean closed;

        private Player(int number, @NotNull AtomicReference<Throwable> problem) {
            this.problem = problem;
            this.media = new FakeMedia(180, 60.0D, 10 + (number * 10), ((number % 2) == 0) ? 144_000 : 0, System::nanoTime);
            this.media.decodeNanos = 200_000L * (number + 1);
            this.engine = new PlaybackEngine(this.media, this, new FakeAudioOutput(System::nanoTime), this, this.events::add, AudioThread.INSTANCE::wake, System::nanoTime);
        }

        private void render() {
            this.engine.renderFrame();
            Runnable event;
            while ((event = this.events.poll()) != null) event.run();
        }

        @Override
        public void stage(@NotNull DecodedPicture picture) {
            long time = FakeMedia.readTime(picture);
            // Loops only add whole lengths of the video (3 seconds, apart from rounding), so a picture that got reused too early would have the wrong pixels
            long difference = Math.floorMod((picture.timestamp - time) + 1000L, 3_000_000L) - 1000L;
            if (Math.abs(difference) >= 1000L) this.problem.compareAndSet(null, new AssertionError("Picture " + picture.timestamp + " has the pixels of " + time));
            if (this.closed) this.problem.compareAndSet(null, new AssertionError("The sink is closed already"));
            this.stagedTime = time;
        }

        @Override
        public boolean uploadStaged() {
            if (this.stagedTime < 0L) this.problem.compareAndSet(null, new AssertionError("There is no staged picture"));
            // Now and then the GPU is busy
            if ((this.shown % 7) == 3) {
                this.shown++;
                return false;
            }
            this.stagedTime = -1L;
            this.shown++;
            return true;
        }

        @Override
        public void close() {
            this.closed = true;
        }

        @Override
        public void onStateChanged(@NotNull VideoPlayerState oldState, @NotNull VideoPlayerState newState) {
            // No state change may get lost or come in the wrong order
            if (oldState != this.state) this.problem.compareAndSet(null, new AssertionError("The state was " + this.state + " and not " + oldState));
            this.state = newState;
        }

        @Override
        public void onLooped(int completedCycles) {
        }

        @Override
        public void onEnded() {
        }

        @Override
        public void onFailed(@NotNull Exception failure) {
            this.problem.compareAndSet(null, failure);
        }

    }

}
