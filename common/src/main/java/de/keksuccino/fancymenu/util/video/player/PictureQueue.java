package de.keksuccino.fancymenu.util.video.player;

import de.keksuccino.fancymenu.util.video.av1.DecodedPicture;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * The finished pictures that wait to get shown, and the decision which one comes next. The queue owns its pictures and releases the ones that never get shown.<br>
 * Not thread-safe.<br><br>
 *
 * When the video and the game have nearly the same frame rate, the time of a picture can stay close to the moment the game renders for many seconds. Just comparing both
 * would then show one picture twice and leave out the next one again and again, because the times always differ by a little bit. So there is a tolerance on both sides: a
 * picture may come a bit too early if there would be nothing new to show otherwise, and a picture that is only a bit too late still gets its own frame, even if the next one
 * is due already. Like this, a picture gets repeated or left out only once in a while, when it's really needed.
 */
final class PictureQueue {

    private final ArrayDeque<DecodedPicture> pictures = new ArrayDeque<>();

    /**
     * Pictures that are already in the queue, but come at the same time or later, get thrown away. That happens at the end of a loop whose last pictures don't get shown completely.
     */
    void add(@NotNull DecodedPicture picture) {
        while (!this.pictures.isEmpty() && (this.pictures.peekLast().timestamp >= picture.timestamp)) this.pictures.pollLast().release();
        this.pictures.addLast(picture);
    }

    int size() {
        return this.pictures.size();
    }

    boolean isEmpty() {
        return this.pictures.isEmpty();
    }

    /**
     * Returns the picture that should get shown at the time, or NULL if the current one should stay. Doesn't change the queue.
     *
     * @param tolerance Less than half of the time between two pictures.
     */
    @Nullable
    DecodedPicture findDue(long time, long tolerance) {
        DecodedPicture due = null;
        for (DecodedPicture picture : this.pictures) {
            if (picture.timestamp > (time - tolerance)) {
                // Not clearly due, so it only gets shown if there is nothing else to show
                return ((due == null) && (picture.timestamp <= (time + tolerance))) ? picture : due;
            }
            due = picture;
        }
        return due;
    }

    @Nullable
    DecodedPicture getFirst() {
        return this.pictures.peekFirst();
    }

    /**
     * Returns the first picture that comes after the time.
     */
    @Nullable
    DecodedPicture findAfter(long time) {
        for (DecodedPicture picture : this.pictures) {
            if (picture.timestamp > time) return picture;
        }
        return null;
    }

    /**
     * Takes a picture out of the queue, which then belongs to the caller. The pictures before it get thrown away.
     */
    void take(@NotNull DecodedPicture picture) {
        while (this.pictures.peekFirst() != picture) this.pictures.removeFirst().release();
        this.pictures.removeFirst();
    }

    /**
     * Throws all pictures away that would never get shown anymore, because a later one is due already.
     */
    void dropLate(long time) {
        Iterator<DecodedPicture> iterator = this.pictures.iterator();
        int late = 0;
        while (iterator.hasNext() && (iterator.next().timestamp <= time)) late++;
        for (int i = 1; i < late; i++) this.pictures.removeFirst().release();
    }

    void clear() {
        DecodedPicture picture;
        while ((picture = this.pictures.pollFirst()) != null) picture.release();
    }

}
