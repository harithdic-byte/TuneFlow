package com.tuneflow.client.net;

import com.google.gson.Gson;
import com.tuneflow.core.media.TrackSnapshot;

import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Talks to the TuneFlow Android companion on localhost (same endpoints as 0.1):
 *   GET /now-playing            -> TrackSnapshot JSON
 *   GET /control?action=...     -> play_pause | play | pause | next | previous
 * Every failure collapses into "disconnected"; nothing here can throw into the game.
 */
public final class BridgeApi {
    /** IPv4 loopback is primary; IPv6 loopback is tried when IPv4 is refused (the companion binds both). */
    public static final String BASE4 = "http://127.0.0.1:38765", BASE6 = "http://[::1]:38765";
    public static final String BASE = BASE4;
    private static volatile String base = BASE4;
    private static volatile int lastHttp;
    private static volatile String lastTitle = "", lastReasonText = "";
    private static volatile boolean lastNotif = true;
    private static volatile int lastSessions;
    private static final Gson GSON = new Gson();
    private static final ExecutorService CONTROLS = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TuneFlow-Media-Control");
        t.setDaemon(true);
        return t;
    });

    private static volatile String lastStatus = "not checked yet";
    private static volatile String lastError = "";
    private static volatile String lastBody = "";
    private static volatile long lastOkMs, lastTryMs;
    private static volatile int okCount, failCount;
    private static volatile String lastLogged = "";

    private BridgeApi() {}

    /** Human readable state of the Android companion link, for the settings screen. */
    public static String status() { return lastStatus; }

    /** Multi-line report for /tuneflow diag. */
    public static java.util.List<String> diagnostics() {
        java.util.List<String> l = new java.util.ArrayList<>();
        long now = System.currentTimeMillis();
        l.add("Address: " + base + "/now-playing  port 38765 (Spotify OAuth uses 38766, a different port)");
        l.add("State: " + lastStatus);
        l.add("Link: " + LinkHub.LINK.summary(now));
        for (var st : LinkHub.LATENCY.all()) l.add("Latency " + st.line());
        l.add("Protocol: " + (pushCapable ? "push (long-poll, change counter " + seq + ")" : "polling (companion has no push support - update the APK)"));
        l.add("Requests ok/failed: " + okCount + "/" + failCount + (lastOkMs > 0 ? ", last success " + (now - lastOkMs) / 1000 + "s ago" : ", never succeeded"));
        if (!lastError.isEmpty()) l.add("Last error: " + lastError);
        if (!lastBody.isEmpty()) l.add("Last reply: " + lastBody);
        l.add("Server Connection: " + (okCount > 0 && lastOkMs > 0 && now - lastOkMs < 10_000 ? "PASS" : "FAIL") + "  (" + probe() + ")");
        if (okCount > 0) {
            l.add("Notification Access: " + (lastNotif ? "PASS" : "FAIL - grant it in the companion app"));
            l.add("MediaSession: " + (lastSessions > 0 || lastBody.contains("\"title\"") ? "PASS (" + lastSessions + " session(s))" : "FAIL - no active media session (start playing in Spotify)"));
            l.add("Now Playing: " + (lastBody.contains("\"title\"") ? "PASS - " + lastTitle : "FAIL - " + (lastReasonText.isEmpty() ? "no track" : lastReasonText)));
        }
        l.add("Hint: " + hint());
        return l;
    }

    /** Raw TCP probe of the companion port, to tell "nothing listening" from "blocked" from "slow". */
    private static String probe() {
        StringBuilder sb = new StringBuilder();
        for (String host : new String[] { "127.0.0.1", "[::1]", "localhost" }) {
            long t0 = System.nanoTime();
            try (java.net.Socket so = new java.net.Socket()) {
                so.connect(new java.net.InetSocketAddress(java.net.InetAddress.getByName(host.replace("[", "").replace("]", "")), 38765), 1200);
                sb.append(host).append(" connect OK (").append((System.nanoTime() - t0) / 1_000_000).append(" ms); ");
            } catch (Exception e) {
                sb.append(host).append(" -> ").append(e.getClass().getSimpleName()).append(": ").append(e.getMessage()).append("; ");
            }
        }
        return sb.toString();
    }

    private static String hint() {
        String e = lastError;
        if (e.contains("Permission denied") || e.contains("EPERM") || e.contains("Operation not permitted")) return "Android is blocking loopback for the game process; check Battly has network permission";
        if (e.contains("Connection refused") || lastStatus.contains("not running")) return "nothing is listening on 38765: open TuneFlow Companion once (it must show a 'TuneFlow bridge' notification), allow it to run in the background, and make sure Minecraft and the app are on the same device";
        if (lastStatus.contains("Notification access")) return "Companion app > grant Notification access to TuneFlow Companion";
        if (lastStatus.contains("no song info")) return "this app does not publish metadata; try Spotify";
        if (lastStatus.contains("no music session")) return "start playing in Spotify (or another media app); the companion only reads active media sessions";
        if (e.contains("timed out") || e.contains("Timeout")) return "companion is slow or the phone is throttling it; keep the app in the foreground once";
        if (e.contains("reset") || e.contains("EOF")) return "install the newest TuneFlow-Companion.apk (older builds closed the socket too early)";
        if (lastStatus.startsWith("connected")) return "all good";
        return "if Minecraft and the companion run on different devices, 127.0.0.1 will not reach it - they must be on the same device";
    }

    private static String describe(String reason) {
        if (reason == null || reason.isEmpty()) return "companion reachable, nothing playing";
        return switch (reason) {
            case "notification_access_missing" -> "companion reachable, but Notification access is not granted";
            case "stopped" -> "companion reachable, playback stopped";
            case "no_media_session" -> "companion reachable, no music session yet (start playing in Spotify)";
            case "session_without_metadata" -> "companion reachable, the music app exposes no song info";
            default -> "companion: " + reason;
        };
    }

    private static volatile com.tuneflow.core.media.LinkMonitor.Fail lastFailKind = com.tuneflow.core.media.LinkMonitor.Fail.NONE;
    public static com.tuneflow.core.media.LinkMonitor.Fail lastFailKind() { return lastFailKind; }
    public static String lastError() { return lastError; }

    private static com.tuneflow.core.media.LinkMonitor.Fail kindOf(Throwable e, boolean http) {
        var F = com.tuneflow.core.media.LinkMonitor.Fail.class;
        if (http) return com.tuneflow.core.media.LinkMonitor.Fail.HTTP;
        if (e instanceof java.net.ConnectException) return com.tuneflow.core.media.LinkMonitor.Fail.REFUSED;
        if (e instanceof java.net.SocketTimeoutException) return com.tuneflow.core.media.LinkMonitor.Fail.TIMEOUT;
        if (e instanceof java.net.SocketException || e instanceof java.io.EOFException) return com.tuneflow.core.media.LinkMonitor.Fail.RESET;
        if (e instanceof RuntimeException) return com.tuneflow.core.media.LinkMonitor.Fail.BAD_DATA;
        return com.tuneflow.core.media.LinkMonitor.Fail.OTHER;
    }

    private static void fail(String status, Throwable e) {
        lastFailKind = e == null ? com.tuneflow.core.media.LinkMonitor.Fail.HTTP : kindOf(e, false);
        lastStatus = status;
        lastError = e == null ? "" : e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        failCount++;
        if (!status.equals(lastLogged)) { // log only when the state changes, never spam
            lastLogged = status;
            org.slf4j.LoggerFactory.getLogger("TuneFlow").warn("Companion link: {} {}", status, lastError);
        }
    }

    private static volatile boolean connectLevelFailure;

    /** Tries the remembered loopback address first and, if it cannot even connect, the other family in the same poll. */
    public static TrackSnapshot readNowPlaying() { return readNowPlaying(0); }

    /** True when the last request got a valid HTTP answer (even "nothing playing"). False = could not talk to the companion. */
    public static boolean lastRequestOk() { return lastOk; }
    /** The companion supports push (long-poll with a change counter). */
    public static boolean pushCapable() { return pushCapable; }
    public static long lastSeq() { return seq; }

    private static volatile boolean lastOk, pushCapable;
    private static volatile long seq;

    /**
     * @param waitMs 0 = answer now. >0 and the companion supports push = the companion holds the request until the
     *               song / play state changes (or waitMs passed), so changes arrive in milliseconds, not on the next poll.
     */
    public static TrackSnapshot readNowPlaying(long waitMs) {
        String first = base;
        connectLevelFailure = false;
        waitForChange = waitMs;
        TrackSnapshot t = fetch(first);
        if (!t.connected && connectLevelFailure) {
            String other = first.equals(BASE4) ? BASE6 : BASE4;
            connectLevelFailure = false;
            TrackSnapshot t2 = fetch(other);
            if (t2.connected || !connectLevelFailure) { base = other; return t2; }   // other family reachable (even if idle)
            // neither reachable: report the IPv4 failure, which is what matters for the game
            fetch(BASE4);
            base = BASE4;
            return TrackSnapshot.disconnected();
        }
        return t;
    }

    private static volatile long waitForChange;

    private static TrackSnapshot fetch(String baseUrl) {
        HttpURLConnection c = null;
        lastTryMs = System.currentTimeMillis();
        lastOk = false;
        boolean ok = false;
        final long wait = (pushCapable && seq > 0) ? waitForChange : 0;
        try {
            // NO_PROXY: launchers may set a system proxy; loopback must never go through it.
            c = (HttpURLConnection) URI.create(baseUrl + "/now-playing" + (wait > 0 ? "?since=" + seq + "&wait=" + wait : "")).toURL().openConnection(java.net.Proxy.NO_PROXY);
            c.setRequestMethod("GET");
            c.setConnectTimeout(1500);
            c.setReadTimeout((int) (3000 + wait));
            c.setUseCaches(false);
            c.setRequestProperty("Accept", "application/json");
            // keep-alive (default): one TCP connection is reused for every request instead of a new one each time
            int code = c.getResponseCode();
            if (code != 200) { fail("companion answered HTTP " + code, null); return TrackSnapshot.disconnected(); }
            try (var in = c.getInputStream()) {
                String body = new String(in.readNBytes(256 * 1024), StandardCharsets.UTF_8);
                lastBody = body.length() > 200 ? body.substring(0, 200) + "..." : body;
                TrackSnapshot t;
                try { t = GSON.fromJson(body, TrackSnapshot.class); }
                catch (RuntimeException je) { fail("companion sent unreadable data", je); lastFailKind = com.tuneflow.core.media.LinkMonitor.Fail.BAD_DATA; return TrackSnapshot.disconnected(); }
                if (t == null) { fail("companion sent an empty reply", null); lastFailKind = com.tuneflow.core.media.LinkMonitor.Fail.BAD_DATA; return TrackSnapshot.disconnected(); }
                t.recvAt = System.currentTimeMillis();
                ok = true; lastOk = true;
                seq = t.seq; pushCapable = t.seq > 0;
                okCount++; lastOkMs = System.currentTimeMillis(); lastError = ""; lastHttp = 200;
                lastTitle = (t.title == null ? "" : t.title) + (t.artist == null ? "" : " - " + t.artist);
                lastReasonText = t.reason == null ? "" : t.reason;
                lastNotif = t.notificationAccess == null || t.notificationAccess;
                lastSessions = t.sessions;
                if (t.hasTrack()) { lastStatus = "connected: " + t.sourceLabel().toLowerCase() + (t.isPlaying() ? " (playing)" : " (paused)"); lastLogged = ""; }
                else lastStatus = describe(t.reason);
                // prefer the raw 32x32 cover (no ImageIO needed); fall back to the PNG
                if (t.coverUrl != null && t.coverUrl.startsWith("/")) t.artUrl = baseUrl + t.coverUrl;
                else if (t.artUrl != null && t.artUrl.startsWith("/")) t.artUrl = baseUrl + t.artUrl;
                return t;
            }
        } catch (java.net.ConnectException e) {
            connectLevelFailure = true;
            fail("companion app not running (nothing on " + baseUrl.substring(7) + ")", e);
            return TrackSnapshot.disconnected();
        } catch (java.net.SocketTimeoutException e) {
            fail("companion too slow to answer (timeout)", e);
            return TrackSnapshot.disconnected();
        } catch (Exception | LinkageError e) {
            if (e instanceof java.net.SocketException) connectLevelFailure = true;
            fail("companion unreachable (" + e.getClass().getSimpleName() + ")", e);
            return TrackSnapshot.disconnected();
        } finally {
            if (c != null && !ok) { seq = 0; c.disconnect(); }   // failed: forget the counter so the next request is a full read
        }
    }

    public static void control(String action) {
        if (action == null || !action.matches("play_pause|play|pause|next|previous")) return;
        CONTROLS.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) URI.create(base + "/control?action=" + action).toURL().openConnection(java.net.Proxy.NO_PROXY);
                c.setRequestMethod("GET");
                c.setConnectTimeout(500);
                c.setReadTimeout(1500);
                c.setUseCaches(false);
                if (c.getResponseCode() > 0) { try (var in = c.getInputStream()) { in.readNBytes(1024); } catch (Exception ignored) { } } // drain: keeps the connection reusable
                c = null;
            } catch (Exception ignored) {
                // phone not reachable: the HUD will simply show "offline" on the next poll
            } finally {
                if (c != null) c.disconnect();
            }
        });
    }
}
