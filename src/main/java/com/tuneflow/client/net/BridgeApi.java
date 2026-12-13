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
    public static final String BASE = "http://127.0.0.1:38765";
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
        l.add("Address: " + BASE + "/now-playing  (Spotify OAuth uses 38766, not this port)");
        l.add("State: " + lastStatus);
        l.add("Requests ok/failed: " + okCount + "/" + failCount + (lastOkMs > 0 ? ", last success " + (now - lastOkMs) / 1000 + "s ago" : ", never succeeded"));
        if (!lastError.isEmpty()) l.add("Last error: " + lastError);
        if (!lastBody.isEmpty()) l.add("Last reply: " + lastBody);
        l.add("Probe: " + probe());
        l.add("Hint: " + hint());
        return l;
    }

    /** Raw TCP probe of the companion port, to tell "nothing listening" from "blocked" from "slow". */
    private static String probe() {
        StringBuilder sb = new StringBuilder();
        for (String host : new String[] { "127.0.0.1", "localhost" }) {
            long t0 = System.nanoTime();
            try (java.net.Socket so = new java.net.Socket()) {
                so.connect(new java.net.InetSocketAddress(host, 38765), 1200);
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
        if (lastStatus.contains("no music app")) return "start playing in Spotify (or another media app); the companion only reads active media sessions";
        if (e.contains("timed out") || e.contains("Timeout")) return "companion is slow or the phone is throttling it; keep the app in the foreground once";
        if (e.contains("reset") || e.contains("EOF")) return "install the newest TuneFlow-Companion.apk (older builds closed the socket too early)";
        if (lastStatus.startsWith("connected")) return "all good";
        return "if Minecraft and the companion run on different devices, 127.0.0.1 will not reach it - they must be on the same device";
    }

    private static String describe(String reason) {
        if (reason == null || reason.isEmpty()) return "companion reachable, nothing playing";
        return switch (reason) {
            case "notification_access_missing" -> "companion needs Notification access";
            case "no_media_session" -> "no music app is playing";
            default -> "companion: " + reason;
        };
    }

    private static void fail(String status, Throwable e) {
        lastStatus = status;
        lastError = e == null ? "" : e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        failCount++;
        if (!status.equals(lastLogged)) { // log only when the state changes, never spam
            lastLogged = status;
            org.slf4j.LoggerFactory.getLogger("TuneFlow").warn("Companion link: {} {}", status, lastError);
        }
    }

    public static TrackSnapshot readNowPlaying() {
        HttpURLConnection c = null;
        lastTryMs = System.currentTimeMillis();
        try {
            // NO_PROXY: launchers may set a system proxy; loopback must never go through it.
            c = (HttpURLConnection) URI.create(BASE + "/now-playing").toURL().openConnection(java.net.Proxy.NO_PROXY);
            c.setRequestMethod("GET");
            c.setConnectTimeout(1500);
            c.setReadTimeout(3000);
            c.setUseCaches(false);
            c.setRequestProperty("Accept", "application/json");
            c.setRequestProperty("Connection", "close");
            int code = c.getResponseCode();
            if (code != 200) { fail("companion answered HTTP " + code, null); return TrackSnapshot.disconnected(); }
            try (var in = c.getInputStream()) {
                String body = new String(in.readNBytes(256 * 1024), StandardCharsets.UTF_8);
                lastBody = body.length() > 200 ? body.substring(0, 200) + "..." : body;
                TrackSnapshot t;
                try { t = GSON.fromJson(body, TrackSnapshot.class); }
                catch (RuntimeException je) { fail("companion sent unreadable data", je); return TrackSnapshot.disconnected(); }
                if (t == null) { fail("companion sent an empty reply", null); return TrackSnapshot.disconnected(); }
                okCount++; lastOkMs = System.currentTimeMillis(); lastError = "";
                if (t.hasTrack()) { lastStatus = "connected: " + t.sourceLabel().toLowerCase() + (t.isPlaying() ? " (playing)" : " (paused)"); lastLogged = ""; }
                else lastStatus = describe(t.reason);
                // prefer the raw 32x32 cover (no ImageIO needed); fall back to the PNG
                if (t.coverUrl != null && t.coverUrl.startsWith("/")) t.artUrl = BASE + t.coverUrl;
                else if (t.artUrl != null && t.artUrl.startsWith("/")) t.artUrl = BASE + t.artUrl;
                return t;
            }
        } catch (java.net.ConnectException e) {
            fail("companion app not running (nothing on 127.0.0.1:38765)", e);
            return TrackSnapshot.disconnected();
        } catch (java.net.SocketTimeoutException e) {
            fail("companion too slow to answer (timeout)", e);
            return TrackSnapshot.disconnected();
        } catch (Exception | LinkageError e) {
            fail("companion unreachable (" + e.getClass().getSimpleName() + ")", e);
            return TrackSnapshot.disconnected();
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public static void control(String action) {
        if (action == null || !action.matches("play_pause|play|pause|next|previous")) return;
        CONTROLS.execute(() -> {
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) URI.create(BASE + "/control?action=" + action).toURL().openConnection(java.net.Proxy.NO_PROXY);
                c.setRequestMethod("GET");
                c.setConnectTimeout(500);
                c.setReadTimeout(1000);
                c.getResponseCode();
            } catch (Exception ignored) {
                // phone not reachable: the HUD will simply show "offline" on the next poll
            } finally {
                if (c != null) c.disconnect();
            }
        });
    }
}
