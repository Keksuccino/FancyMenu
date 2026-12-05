package de.keksuccino.fancymenu.testing;

import de.keksuccino.fancymenu.customization.placeholder.PlaceholderParser;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Sets the global placeholder caching of {@link PlaceholderParser} for tests and restores the caching that was active before.
 *
 * <p>Register it with {@code @ExtendWith(TestPlaceholderCaching.class)} to switch caching off for every test of a class. Tests of such
 * a class can switch caching with {@link #off()} and {@link #on()} without closing the result, because the extension restores the caching
 * after every test. Anywhere else, use {@link #off()} and {@link #on()} in a try-with-resources block.</p>
 */
public final class TestPlaceholderCaching implements BeforeEachCallback, AfterEachCallback {

    private static final ExtensionContext.Namespace NAMESPACE = ExtensionContext.Namespace.create(TestPlaceholderCaching.class);
    private static final String RESTORE_KEY = "restore";

    /** Switches placeholder caching off until the returned {@link Restore} gets closed. */
    @NotNull
    public static Restore off() {
        return set(new PlaceholderParser.PlaceholderCachingController(() -> false, () -> 0L));
    }

    /** Switches placeholder caching on, with a caching duration of one minute, until the returned {@link Restore} gets closed. */
    @NotNull
    public static Restore on() {
        return set(new PlaceholderParser.PlaceholderCachingController(() -> true, () -> 60000L));
    }

    @NotNull
    private static Restore set(@NotNull PlaceholderParser.PlaceholderCachingController controller) {
        PlaceholderParser.PlaceholderCachingController previous = PlaceholderParser.getPlaceholderCachingController();
        PlaceholderParser.setPlaceholderCachingController(controller);
        return () -> PlaceholderParser.setPlaceholderCachingController(previous);
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        context.getStore(NAMESPACE).put(RESTORE_KEY, off());
    }

    @Override
    public void afterEach(ExtensionContext context) {
        Restore restore = context.getStore(NAMESPACE).remove(RESTORE_KEY, Restore.class);
        if (restore != null) restore.close();
    }

    /** Restores the placeholder caching that was active before it got changed. */
    @FunctionalInterface
    public interface Restore extends AutoCloseable {

        @Override
        void close();

    }

}
