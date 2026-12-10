package de.keksuccino.fancymenu.util;

import de.keksuccino.fancymenu.util.lifecycle.ClientShutdownHandler;
import de.keksuccino.fancymenu.util.safety.SafetyBlockNotifier;
import de.keksuccino.fancymenu.util.safety.SafetyBlockedException;
import de.keksuccino.fancymenu.util.threading.FancyMenuExecutors;
import de.keksuccino.fancymenu.util.threading.FancyMenuThreads;
import de.keksuccino.fancymenu.util.window.OffscreenTestClient;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

public class WebUtils {

    private static final Logger LOGGER = LogManager.getLogger();
    private static final URI INTERNET_AVAILABILITY_ENDPOINT = URI.create("https://google.com");
    private static final int INTERNET_AVAILABILITY_TIMEOUT_MILLIS = 3000;
    private static final Duration INTERNET_AVAILABILITY_REFRESH_DELAY = Duration.ofSeconds(20L);
    private static final Duration RESOURCE_CONNECT_TIMEOUT = Duration.ofSeconds(10L);
    private static final Duration RESOURCE_READ_TIMEOUT = Duration.ofSeconds(30L);
    private static final Duration METADATA_CONNECT_TIMEOUT = Duration.ofSeconds(5L);
    private static final Duration METADATA_READ_TIMEOUT = Duration.ofSeconds(5L);
    private static final Duration METADATA_OVERALL_TIMEOUT = Duration.ofSeconds(10L);
    private static final BoundedWebResourceClient.RequestLimits METADATA_LIMITS = new BoundedWebResourceClient.RequestLimits(METADATA_CONNECT_TIMEOUT, METADATA_READ_TIMEOUT, METADATA_OVERALL_TIMEOUT, Long.MAX_VALUE);
    /** Characters that links typed by users often contain, but that URIs only allow in their escaped form. */
    private static final String UNESCAPED_LINK_CHARACTERS = " \"<>\\^`{|}";
    /** The fields of an email link that only fill in the draft. Mail programs also support others, like attaching local files. */
    private static final Set<String> PLAIN_MAIL_LINK_FIELDS = Set.of("to", "cc", "bcc", "subject", "body");

    private static volatile boolean isConnectionAvailable = false;
    private static final InternetAvailabilityMonitor INTERNET_AVAILABILITY_MONITOR = new InternetAvailabilityMonitor(new HttpInternetAvailabilityProbe(INTERNET_AVAILABILITY_ENDPOINT, INTERNET_AVAILABILITY_TIMEOUT_MILLIS, INTERNET_AVAILABILITY_TIMEOUT_MILLIS, endpoint -> (HttpURLConnection) endpoint.toURL().openConnection()), () -> new FixedDelayScheduler.ExecutorFixedDelayScheduler(FancyMenuExecutors.newSingleThreadScheduledExecutor("FancyMenu-WebUtils-ConnectivityCheck")), INTERNET_AVAILABILITY_REFRESH_DELAY, available -> isConnectionAvailable = available);
    private static final BoundedWebResourceClient RESOURCE_CLIENT = new BoundedWebResourceClient(resourceUri -> (HttpURLConnection) resourceUri.toURL().openConnection(), new DeadlineScheduler.ExecutorDeadlineScheduler(FancyMenuExecutors.newSingleThreadScheduledExecutor("FancyMenu-WebUtils-ResourceDeadline")), release -> FancyMenuThreads.startDaemonThread(release, "WebUtils-ResourceRelease"), System::nanoTime);

    public static void init() {
        INTERNET_AVAILABILITY_MONITOR.init();
    }

    /**
     * Cancels all web loads that still run. They fail then, which is no error, so loaders don't log their failures
     * while the client shuts down, see {@link ClientShutdownHandler#isShuttingDown()}.
     */
    public static void shutdown() {
        try {
            int cancelledRequests = RESOURCE_CLIENT.shutdown();
            if (cancelledRequests > 0) LOGGER.info("[FANCYMENU] Cancelled {} unfinished web requests during client shutdown.", cancelledRequests);
        } finally {
            INTERNET_AVAILABILITY_MONITOR.shutdown();
        }
    }

    /**
     * Checks if an internet connection is available.
     * The method can be called in the main thread, since the value it returns is updated asynchronously every 20 seconds.
     *
     * Before the first asynchronous probe completes, this deliberately reports false instead of assuming an
     * unverified connection is available.
     *
     * @return true if the latest internet availability probe succeeded, false otherwise
     */
    public static boolean isInternetAvailable() {
        return isConnectionAvailable;
    }

    /**
     * Opens an HTTP(S) resource with the conservative {@link WebResourceType#GENERAL} limits. The returned stream owns
     * its response connection and must be closed when the caller stops before EOF; EOF, failure, deadline, and shutdown
     * also release it automatically.
     */
    @Nullable
    public static InputStream openResourceStream(@NotNull String resourceURL) {
        return openResourceStream(resourceURL, WebResourceType.GENERAL);
    }

    /**
     * Opens an HTTP(S) resource with limits selected for its consumption model. The byte limit is enforced while
     * streaming even when the response omits Content-Length, and the overall deadline is cumulative across all reads.
     *
     * @return The stream, or null when the URL is no HTTP(S) URL or the resource can't get opened, which gets logged.
     */
    @Nullable
    public static InputStream openResourceStream(@NotNull String resourceURL, @NotNull WebResourceType resourceType) {
        if (parseHttpUri(resourceURL) == null) return null;
        try {
            return openResourceStreamOrThrow(resourceURL, resourceType);
        } catch (Exception ex) {
            // Shutting down the client cancels all web loads, which is no error
            if (!ClientShutdownHandler.isShuttingDown()) LOGGER.error("[FANCYMENU] Failed to open bounded web resource stream: {}", resourceURL, ex);
        }
        return null;
    }

    /**
     * Same as {@link #openResourceStream(String, WebResourceType)}, but throws why the resource can't get opened instead of logging it,
     * so loaders can report it as part of their own failure.
     */
    @NotNull
    public static InputStream openResourceStreamOrThrow(@NotNull String resourceURL, @NotNull WebResourceType resourceType) throws IOException {
        URI resourceUri = parseHttpUri(resourceURL);
        if (resourceUri == null) throw new IOException("Not an HTTP(S) URL: " + resourceURL);
        return RESOURCE_CLIENT.openResourceStream(resourceUri, Objects.requireNonNull(resourceType, "resourceType").limits());
    }

    @Nullable
    public static String getMimeType(@NotNull String url) {
        URI resourceUri = parseHttpUri(url);
        if (resourceUri == null) return null;
        try {
            return RESOURCE_CLIENT.getMimeType(resourceUri, METADATA_LIMITS);
        } catch (Exception ignore) {}
        return null;
    }

    public static boolean isValidUrl(@Nullable String url) {
        URI resourceUri = parseHttpUri(url);
        if (resourceUri == null) return false;
        try {
            return RESOURCE_CLIENT.isValidUrl(resourceUri, METADATA_LIMITS);
        } catch (Exception ignored) {}
        return false;
    }

    /**
     * Opens the link in the default browser or mail program of the user. Only http and https web links and plain email links get opened,
     * because the system opens everything else, like local files, with programs that can run code. Tells the user with a dialog when a
     * link got blocked.
     */
    public static void openWebLink(@NotNull String url) {
        URI uri = parseOpenableLink(url);
        if (uri == null) {
            SafetyBlockNotifier.notifyBlocked(Component.translatable("fancymenu.actions.openlink"), new SafetyBlockedException(SafetyBlockedException.Reason.UNSAFE_LINK, url));
            return;
        }
        // Test clients must never open anything on the screen of the user, see TESTING_GUIDELINES.md
        if (OffscreenTestClient.isEnabled()) {
            LOGGER.info("[FANCYMENU] Off-screen test client mode: Skipped opening the link {}", uri);
            return;
        }
        Util.getPlatform().openUri(uri);
    }

    /**
     * @return The link as URI if it's an http or https web link with a host, or an email link that only fills in the address, subject,
     * text, CC and BCC of the draft, or null if it's anything else.
     */
    @Nullable
    public static URI parseOpenableLink(@Nullable String url) {
        if (url == null) return null;
        String link = url.trim();
        StringBuilder escapedLink = new StringBuilder();
        for (int i = 0; i < link.length(); i++) {
            char c = link.charAt(i);
            // A percent sign only starts an escape when two hex digits follow, like in "50%" it's just a percent sign
            boolean lonePercentSign = (c == '%') && ((i + 2 >= link.length()) || (Character.digit(link.charAt(i + 1), 16) < 0) || (Character.digit(link.charAt(i + 2), 16) < 0));
            if (lonePercentSign || (UNESCAPED_LINK_CHARACTERS.indexOf(c) >= 0)) {
                escapedLink.append('%').append(String.format(Locale.ROOT, "%02X", (int) c));
            } else {
                escapedLink.append(c);
            }
        }
        URI uri;
        try {
            uri = URI.create(escapedLink.toString());
        } catch (IllegalArgumentException ex) {
            return null;
        }
        String scheme = uri.getScheme();
        if (scheme == null) return null;
        if (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) {
            return ((uri.getRawAuthority() != null) && !uri.getRawAuthority().isBlank()) ? uri : null;
        }
        return (scheme.equalsIgnoreCase("mailto") && isPlainMailLink(uri)) ? uri : null;
    }

    /**
     * Some mail programs attach local files to the draft when an email link asks for it, so email links may only fill in the
     * fields of {@link #PLAIN_MAIL_LINK_FIELDS}.
     */
    private static boolean isPlainMailLink(@NotNull URI mailLink) {
        String schemeSpecificPart = mailLink.getRawSchemeSpecificPart();
        if (schemeSpecificPart == null) return false;
        int queryStart = schemeSpecificPart.indexOf('?');
        if (queryStart < 0) return true;
        String query = schemeSpecificPart.substring(queryStart + 1);
        // Some mail programs also split fields at semicolons, which would let a field hide behind the value of an allowed one
        if (query.indexOf(';') >= 0) return false;
        for (String field : query.split("&")) {
            if (field.isEmpty()) continue;
            int nameEnd = field.indexOf('=');
            String name = (nameEnd >= 0) ? field.substring(0, nameEnd) : field;
            try {
                // Field names can be escaped too, like "%61ttach" for "attach"
                name = URLDecoder.decode(name, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
            } catch (IllegalArgumentException ex) {
                return false;
            }
            if (!PLAIN_MAIL_LINK_FIELDS.contains(name)) return false;
        }
        return true;
    }

    @Nullable
    private static URI parseHttpUri(@Nullable String value) {
        if (value == null) return null;
        try {
            URI uri = URI.create(value);
            String scheme = uri.getScheme();
            if ((scheme == null) || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) return null;
            return uri;
        } catch (Exception ignored) {
            return null;
        }
    }

    /**
     * Download policies sized for FancyMenu's built-in consumers. Buffered formats stay below practical Java-array
     * bounds, while FMA/AFMA and MP4 streams receive larger disk-spooling allowances without becoming unbounded.
     */
    public enum WebResourceType {
        TEXT(8L * 1024L * 1024L, Duration.ofMinutes(1L)),
        IMAGE(128L * 1024L * 1024L, Duration.ofMinutes(3L)),
        BUFFERED_ANIMATED_TEXTURE(256L * 1024L * 1024L, Duration.ofMinutes(5L)),
        STREAMED_ANIMATED_ARCHIVE(2L * 1024L * 1024L * 1024L, Duration.ofMinutes(10L)),
        AUDIO(512L * 1024L * 1024L, Duration.ofMinutes(10L)),
        VIDEO(2L * 1024L * 1024L * 1024L, Duration.ofMinutes(10L)),
        GENERAL(256L * 1024L * 1024L, Duration.ofMinutes(5L));

        private final BoundedWebResourceClient.RequestLimits limits;

        WebResourceType(long maximumBytes, @NotNull Duration overallTimeout) {
            this.limits = new BoundedWebResourceClient.RequestLimits(RESOURCE_CONNECT_TIMEOUT, RESOURCE_READ_TIMEOUT, overallTimeout, maximumBytes);
        }

        private @NotNull BoundedWebResourceClient.RequestLimits limits() {
            return this.limits;
        }
    }

}
