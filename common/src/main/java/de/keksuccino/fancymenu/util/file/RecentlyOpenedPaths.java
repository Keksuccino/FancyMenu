package de.keksuccino.fancymenu.util.file;

import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Remembers the real paths FancyMenu opened with the default program of the system during the last seconds, so FancyMenu's own features
 * can't change them in that time, see {@link ProtectedGameFiles}.
 *
 * <p>The system opens paths in the background, after FancyMenu checked them. Without this, actions running right after the open could
 * replace a checked folder with a file of the same name, like a script, and the system would open that file instead.</p>
 */
final class RecentlyOpenedPaths {

    private static final long LOCK_DURATION_NANOS = TimeUnit.SECONDS.toNanos(10);
    private static final List<OpenedPath> OPENED_PATHS = new ArrayList<>();

    private RecentlyOpenedPaths() {
    }

    /**
     * Keeps the path and its parent folders from changing for a few seconds.
     *
     * @param realPath The real path that gets opened, with all links resolved.
     */
    static void add(@NotNull Path realPath) {
        long now = System.nanoTime();
        synchronized (OPENED_PATHS) {
            removeExpired(now);
            OPENED_PATHS.add(new OpenedPath(realPath, now + LOCK_DURATION_NANOS));
        }
    }

    /**
     * @param realPath A real path, with all links resolved.
     * @return If FancyMenu opened this path, or something inside it, during the last seconds.
     */
    static boolean isOpenedAtOrBelow(@NotNull Path realPath) {
        long now = System.nanoTime();
        synchronized (OPENED_PATHS) {
            removeExpired(now);
            for (OpenedPath openedPath : OPENED_PATHS) {
                if (openedPath.realPath.startsWith(realPath)) return true;
            }
            return false;
        }
    }

    private static void removeExpired(long now) {
        OPENED_PATHS.removeIf(openedPath -> (now - openedPath.expiresAtNanos) >= 0);
    }

    private record OpenedPath(@NotNull Path realPath, long expiresAtNanos) {
    }

}
