package com.tuneflow.companion;

import android.content.ComponentName;
import android.content.ContentResolver;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Local bridge for the TuneFlow Minecraft mod. Listens on 127.0.0.1:38765 only (never on the network):
 *   GET /now-playing                      -> JSON describing the current media session
 *   GET /art?k=...                        -> PNG of the album art (when the player exposes it)
 *   GET /control?action=play_pause|play|pause|next|previous
 * Reads the real MediaSession of whatever app is playing (Spotify, YouTube Music, ...). It never
 * invents a track: with no session it reports connected=false plus a reason.
 */
final class Bridge {
    static final int PORT = 38765;
    private static final String SPOTIFY = "com.spotify.music";

    // ---- server state. "Running" is only ever reported after the socket really bound AND a loopback request succeeded.
    private static final class Listener {
        final String label;            // "IPv4 127.0.0.1" / "IPv6 ::1"
        volatile ServerSocket socket;
        volatile String error = "";    // bind error, empty when bound
        volatile boolean selfOk;       // a real HTTP request to this address succeeded
        volatile String selfInfo = "not tested";
        Listener(String l) { label = l; }
        boolean listening() { return socket != null && !socket.isClosed() && socket.isBound(); }
    }

    private static final Listener V4 = new Listener("IPv4 127.0.0.1");
    private static final Listener V6 = new Listener("IPv6 ::1");
    private static Context app;
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "TuneFlow-Bridge");
        t.setDaemon(true);
        return t;
    });
    private static volatile String lastArtKey = "";
    private static volatile byte[] lastArt = new byte[0];
    private static volatile byte[] lastCover = new byte[0];
    private static volatile long lastGameRequestMs;      // last request from anything other than our own self-test
    private static volatile int gameRequests;
    private static volatile String lastGameRemote = "";
    private static volatile long startedMs;
    static final long BOOT = System.currentTimeMillis();   // run id: lets the game tell a restart from a stale answer
    private static volatile long evAt = System.currentTimeMillis();   // wall time of the last media event we acted on

    private Bridge() {}

    /**
     * Binds the loopback port explicitly on IPv4 127.0.0.1 (what the game connects to) and, best effort, on IPv6 ::1.
     * Do NOT use InetAddress.getLoopbackAddress(): on Android it can resolve to ::1, which leaves 127.0.0.1 refusing
     * connections even though the server "is running".
     */
    static synchronized void start(Context ctx) {
        app = ctx.getApplicationContext();
        if (startedMs == 0) startedMs = System.currentTimeMillis();
        startWatcher();
        bind(V4, new byte[] { 127, 0, 0, 1 });
        bind(V6, new byte[] { 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1 });
        if (!V4.listening()) {
            // port busy or bind refused: retry shortly instead of giving up for good
            POOL.execute(() -> {
                try { Thread.sleep(500); } catch (InterruptedException ignored) { }
                if (app != null) start(app);
            });
        }
    }

    private static void bind(final Listener l, byte[] addr) {
        if (l.listening()) return;
        try {
            final ServerSocket ss = new ServerSocket();
            ss.setReuseAddress(true);
            ss.bind(new java.net.InetSocketAddress(InetAddress.getByAddress(addr), PORT), 16);
            l.socket = ss;
            l.error = "";
            POOL.execute(() -> {
                while (!ss.isClosed()) {
                    try {
                        final Socket s = ss.accept();
                        POOL.execute(() -> BridgeHttp.serve(s, BACKEND, HUB));
                    } catch (Exception e) {
                        if (ss.isClosed()) break;
                    }
                }
            });
            POOL.execute(() -> verify(l));
        } catch (Exception e) {
            l.socket = null;
            l.error = e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /** Proves the listener works by making a real HTTP request to it. */
    private static void verify(Listener l) {
        l.selfInfo = httpSelf(l == V4 ? "127.0.0.1" : "::1");
        l.selfOk = l.selfInfo.startsWith("OK");
    }

    /** True only when the IPv4 loopback listener is bound and answered a real request (what Minecraft connects to). */
    static boolean running() { return V4.listening() && V4.selfOk; }

    /** HTTP GET /ping to our own server, exactly as a client would do it. */
    private static String httpSelf(String host) {
        long t0 = System.nanoTime();
        try (Socket so = new Socket()) {
            so.connect(new java.net.InetSocketAddress(InetAddress.getByName(host), PORT), 1500);
            so.setSoTimeout(2500);
            OutputStream o = so.getOutputStream();
            o.write(("GET /ping HTTP/1.1\r\nHost: " + host + "\r\nX-TuneFlow-Self: 1\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            o.flush();
            InputStream in = so.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] tmp = new byte[1024];
            for (int n; (n = in.read(tmp)) > 0; ) bo.write(tmp, 0, n);
            String r = new String(bo.toByteArray(), StandardCharsets.UTF_8);
            long ms = (System.nanoTime() - t0) / 1_000_000;
            return r.startsWith("HTTP/1.1 200") ? "OK (" + ms + " ms)" : "connected but unexpected reply: " + r.substring(0, Math.min(40, r.length()));
        } catch (Exception e) {
            return "FAILED " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    /** Full diagnostic run, PASS/FAIL per stage, shown on the app screen. */
    static List<String> diagnose() {
        List<String> l = new ArrayList<>();
        String v4 = httpSelf("127.0.0.1");
        V4.selfInfo = v4; V4.selfOk = v4.startsWith("OK");
        String v6 = httpSelf("::1");
        V6.selfInfo = v6; V6.selfOk = v6.startsWith("OK");
        l.add(line(V4.listening() || V6.listening(), "Server Bind", "IPv4: " + (V4.listening() ? "bound" : "FAILED " + V4.error) + " | IPv6: " + (V6.listening() ? "bound" : "not bound " + V6.error)));
        l.add(line(V4.listening(), "Server Listening (127.0.0.1:" + PORT + ")", V4.listening() ? "yes" : "no - the game connects to 127.0.0.1, so it will be refused"));
        l.add(line(V4.selfOk, "Local HTTP Request 127.0.0.1", v4));
        l.add(line(V6.selfOk, "Local HTTP Request ::1 (optional)", v6));
        long ago = lastGameRequestMs == 0 ? -1 : (System.currentTimeMillis() - lastGameRequestMs) / 1000;
        l.add(line(ago >= 0 && ago < 15, "Minecraft Connection", ago < 0 ? "no request from the game yet" : gameRequests + " requests, last " + ago + " s ago from " + lastGameRemote));
        boolean acc = notificationAccess();
        l.add(line(acc, "Notification Access", acc ? "granted" : "NOT granted: Settings > Notification access > TuneFlow Companion"));
        boolean bo = batteryOptimized();
        l.add(line(!bo, "Battery optimization", bo ? "ON for this app: Android may freeze it in the background (Settings > Battery > TuneFlow Companion > Unrestricted)" : "not restricted"));
        Pick p = pick();
        l.add(line(p.controller != null, "MediaSession", p.controller != null ? "active: " + p.controller.getPackageName() + " (" + p.sessions + " session(s))"
            : p.reason.equals("no_media_session") ? "none yet - the server is fine, start playing in Spotify" : p.reason));
        boolean meta = p.controller != null && p.controller.getMetadata() != null && p.controller.getMetadata().getString(MediaMetadata.METADATA_KEY_TITLE) != null;
        l.add(line(meta, "Spotify Metadata", meta ? "title/artist readable" : "no title in the session"));
        String json = snapshotJson();
        l.add(line(json.contains("\"title\":\""), "Now Playing Response", json.length() > 160 ? json.substring(0, 160) + "..." : json));
        return l;
    }

    private static String line(boolean ok, String name, String info) { return (ok ? "PASS  " : "FAIL  ") + name + ": " + info; }

    static boolean notificationAccess() {
        try {
            String flat = android.provider.Settings.Secure.getString(app.getContentResolver(), "enabled_notification_listeners");
            return flat != null && flat.contains(app.getPackageName());
        } catch (Exception e) { return false; }
    }

    // ------------------------------------------------------------------ http (BridgeHttp does the protocol)

    private static final BridgeHttp.Backend BACKEND = new BridgeHttp.Backend() {
        @Override public String nowPlayingJson(long seq) { return live.json(seq); }
        @Override public byte[] art(String key) { return artFor(key); }
        @Override public byte[] cover(String key) { return coverFor(key); }
        @Override public boolean control(String action) { return Bridge.control(action); }
        @Override public String pingJson() { return "{\"ok\":true,\"app\":\"TuneFlow Companion\",\"port\":" + PORT + ",\"proto\":2,\"boot\":" + BOOT + ",\"batteryOptimized\":" + batteryOptimized() + ",\"seq\":" + HUB.seq() + "}"; }
        @Override public void onRequest(String remote, boolean self) {
            if (!self) { lastGameRequestMs = System.currentTimeMillis(); gameRequests++; lastGameRemote = remote; }
        }
    };

    // ------------------------------------------------------------------ media session

    /** Result of looking at the active sessions (used by diagnostics only; the hot path reads {@link #live}). */
    static final class Pick {
        MediaController controller;
        String reason = "";
        int sessions;
    }

    static Pick pick() {
        Pick p = new Pick();
        try {
            MediaSessionManager msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> list = msm.getActiveSessions(new ComponentName(app, MediaListenerService.class));
            p.sessions = list == null ? 0 : list.size();
            p.controller = best(list);
            if (p.controller == null) p.reason = "no_media_session";
        } catch (SecurityException e) {
            p.reason = "notification_access_missing";
        } catch (Exception e) {
            p.reason = "error_" + e.getClass().getSimpleName();
        }
        return p;
    }

    private static MediaController best(List<MediaController> list) {
        if (list == null) return null;
        MediaController best = null;
        int bestScore = -1;
        for (MediaController c : list) {
            if (c.getMetadata() == null) continue;
            PlaybackState st = c.getPlaybackState();
            boolean playing = st != null && (st.getState() == PlaybackState.STATE_PLAYING || st.getState() == PlaybackState.STATE_BUFFERING);
            int score = (playing ? 2 : 0) + (SPOTIFY.equals(c.getPackageName()) ? 1 : 0);
            if (score > bestScore) { best = c; bestScore = score; }
        }
        return best;
    }

    // ---- event-driven state: MediaController callbacks update `live` and bump HUB, so requests never touch binder.

    /** Immutable snapshot of what is playing. Position is stored as an anchor and extrapolated when the JSON is built. */
    static final class Live {
        MediaController controller;        // for control() without another binder lookup
        String title, artist, album, pkg, key = "", reason = "starting";
        boolean connected, playing, ticking, notif;
        long durMs, posBase, posAtElapsed;
        float speed = 1f;
        int sessions;

        long position() {
            long pos = posBase;
            if (ticking) pos += (long) ((SystemClock.elapsedRealtime() - posAtElapsed) * speed);
            if (durMs > 0 && pos > durMs) pos = durMs;
            return Math.max(0, pos);
        }

        String json(long seq) {
            if (!connected) {
                return "{\"connected\":false,\"seq\":" + seq + ",\"boot\":" + BOOT + ",\"evAt\":" + evAt + ",\"sentAt\":" + System.currentTimeMillis() + ",\"reason\":" + q(reason) + ",\"notificationAccess\":" + notif + ",\"sessions\":" + sessions + "}";
            }
            boolean hasArt = key.equals(lastArtKey) && lastArt.length > 0;
            StringBuilder sb = new StringBuilder(256);
            sb.append("{\"connected\":true,\"seq\":").append(seq).append(",\"boot\":").append(BOOT).append(",\"evAt\":").append(evAt)
                .append(",\"sentAt\":").append(System.currentTimeMillis()).append(",\"speed\":").append(ticking ? speed : 1f).append(",\"title\":").append(q(title)).append(",\"artist\":").append(q(artist))
                .append(",\"album\":").append(q(album)).append(",\"packageName\":").append(q(pkg))
                .append(",\"sessions\":").append(sessions).append(",\"state\":").append(q(playing ? "playing" : "paused"))
                .append(",\"positionMs\":").append(position()).append(",\"durationMs\":").append(durMs);
            if (hasArt) sb.append(",\"artUrl\":").append(q("/art?k=" + key)).append(",\"coverUrl\":").append(q("/cover?k=" + key));
            return sb.append('}').toString();
        }
    }

    static volatile Live live = new Live();
    static final StateHub HUB = new StateHub();
    private static HandlerThread mediaThread;
    private static Handler mh;
    private static boolean watching;
    private static final List<MediaController> watched = new ArrayList<>();

    private static final MediaController.Callback CB = new MediaController.Callback() {
        @Override public void onMetadataChanged(MediaMetadata m) { refresh(); }
        @Override public void onPlaybackStateChanged(PlaybackState st) { refresh(); }
        @Override public void onSessionDestroyed() { mh.post(Bridge::attach); }
    };
    private static final MediaSessionManager.OnActiveSessionsChangedListener SESSIONS = list -> attach();

    /** Starts the media watcher once (safe to call repeatedly). */
    private static synchronized void startWatcher() {
        if (mediaThread == null) {
            mediaThread = new HandlerThread("TuneFlow-Media");
            mediaThread.start();
            mh = new Handler(mediaThread.getLooper());
        }
        mh.post(Bridge::attach);
    }

    /** Called when the notification listener (re)connects, so we attach at once instead of waiting for the retry timer. */
    static void onListenerConnected() { if (mh != null) mh.post(Bridge::attach); }

    /** Runs on the media thread. Registers callbacks on every active session and recomputes the state. */
    private static void attach() {
        try {
            MediaSessionManager msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            ComponentName cn = new ComponentName(app, MediaListenerService.class);
            if (!watching) { msm.addOnActiveSessionsChangedListener(SESSIONS, cn, mh); watching = true; }
            List<MediaController> list = msm.getActiveSessions(cn);
            for (MediaController old : watched) { try { old.unregisterCallback(CB); } catch (Exception ignored) { } }
            watched.clear();
            if (list != null) for (MediaController c : list) { try { c.registerCallback(CB, mh); watched.add(c); } catch (Exception ignored) { } }
            refresh();
        } catch (SecurityException e) {
            watching = false;
            publish(noSession("notification_access_missing", 0));
            mh.postDelayed(Bridge::attach, 3000);   // permission is granted later by the user: retry cheaply (no media polling)
        } catch (Exception e) {
            publish(noSession("error_" + e.getClass().getSimpleName(), 0));
            mh.postDelayed(Bridge::attach, 3000);
        }
    }

    private static Live noSession(String reason, int sessions) {
        Live l = new Live();
        l.reason = reason; l.sessions = sessions; l.notif = !reason.equals("notification_access_missing");
        return l;
    }

    /** Recomputes `live` from the watched controllers (media thread, after a callback) and wakes waiting game requests if it changed. */
    private static void refresh() {
        MediaController c = best(watched);
        Live n;
        if (c == null) {
            n = noSession(watched.isEmpty() ? "no_media_session" : "session_without_metadata", watched.size());
        } else if (isStopped(c)) {
            n = noSession("stopped", watched.size());     // stopped/none: never keep showing the previous song
        } else {
            MediaMetadata md = c.getMetadata();
            PlaybackState ps = c.getPlaybackState();
            n = new Live();
            n.controller = c; n.connected = true; n.notif = true; n.reason = ""; n.sessions = watched.size();
            n.title = first(md.getString(MediaMetadata.METADATA_KEY_TITLE), md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
            n.artist = first(md.getString(MediaMetadata.METADATA_KEY_ARTIST), md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
                md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
            n.album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
            n.pkg = c.getPackageName();
            n.durMs = Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
            if (ps != null) {
                int st = ps.getState();
                n.playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING;
                n.ticking = st == PlaybackState.STATE_PLAYING;
                n.posBase = Math.max(0, ps.getPosition());
                n.speed = ps.getPlaybackSpeed() == 0 ? 1f : ps.getPlaybackSpeed();
                long upd = ps.getLastPositionUpdateTime();
                n.posAtElapsed = n.ticking && upd > 0 ? upd : SystemClock.elapsedRealtime();
            }
            n.key = Integer.toHexString(((n.title == null ? "" : n.title) + "|" + (n.artist == null ? "" : n.artist) + "|" + (n.album == null ? "" : n.album)).hashCode());
            loadArt(n.key, md);
        }
        publish(n);
    }

    private static boolean isStopped(MediaController c) {
        PlaybackState ps = c.getPlaybackState();
        if (ps == null) return false;
        int st = ps.getState();
        return st == PlaybackState.STATE_STOPPED || st == PlaybackState.STATE_NONE;
    }

    static boolean batteryOptimized() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) app.getSystemService(Context.POWER_SERVICE);
            return pm != null && !pm.isIgnoringBatteryOptimizations(app.getPackageName());
        } catch (Exception e) { return false; }
    }

    private static void publish(Live n) {
        Live o = live;
        boolean changed = o.connected != n.connected || o.playing != n.playing || o.durMs != n.durMs || o.sessions != n.sessions
            || !n.key.equals(o.key) || !n.reason.equals(o.reason) || o.notif != n.notif
            || (n.connected && o.connected && Math.abs(n.position() - o.position()) > 1200)   // a seek
            || (n.connected && !java.util.Objects.equals(n.title, o.title));
        live = n;
        if (changed) { evAt = System.currentTimeMillis(); HUB.bump(); }
    }

    static String snapshotJson() { return live.json(HUB.seq()); }

    /** Art is decoded in the background (a remote cover may take seconds) so /now-playing always answers instantly. */
    private static boolean loadArt(final String key, final MediaMetadata md) {
        if (key.equals(lastArtKey)) {
            if (lastArt.length > 0 || artInFlight || artTries >= 4) return lastArt.length > 0;
            // same song but the cover was missing last time (Spotify often adds it in a later metadata update): try again
            if (!hasArtSource(md)) return false;
        } else {
            lastArtKey = key;
            lastArt = new byte[0];
            lastCover = new byte[0];
            artTries = 0;
        }
        artTries++;
        artInFlight = true;
        POOL.execute(() -> {
            byte[] png = new byte[0], cover = new byte[0];
            try {
                Bitmap bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (bmp == null) bmp = md.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (bmp == null) bmp = md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (bmp == null) {
                    String uri = first(md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI), md.getString(MediaMetadata.METADATA_KEY_ART_URI),
                        md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI));
                    if (uri != null && !uri.isEmpty()) bmp = fromUri(Uri.parse(uri));
                }
                if (bmp != null) { png = toPng(bmp); cover = toCover(bmp); }
            } catch (Exception ignored) { }
            if (key.equals(lastArtKey)) { lastCover = cover; lastArt = png; if (png.length > 0) HUB.bump(); }
            artInFlight = false;
        });
        return false;
    }

    private static volatile boolean artInFlight;
    private static int artTries;

    private static boolean hasArtSource(MediaMetadata md) {
        return md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) != null || md.getBitmap(MediaMetadata.METADATA_KEY_ART) != null
            || md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON) != null
            || first(md.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI), md.getString(MediaMetadata.METADATA_KEY_ART_URI),
                md.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)) != null;
    }

    private static Bitmap fromUri(Uri uri) {
        String scheme = uri.getScheme();
        if (scheme == null) return null;
        try {
            if (scheme.equals(ContentResolver.SCHEME_CONTENT) || scheme.equals(ContentResolver.SCHEME_ANDROID_RESOURCE)) {
                try (InputStream in = app.getContentResolver().openInputStream(uri)) {
                    return in == null ? null : BitmapFactory.decodeStream(in);
                }
            }
            if (scheme.equals("https") || scheme.equals("http")) {
                java.net.HttpURLConnection c = (java.net.HttpURLConnection) new java.net.URL(uri.toString()).openConnection();
                c.setConnectTimeout(3000); c.setReadTimeout(4000);
                try (InputStream in = c.getInputStream()) { return BitmapFactory.decodeStream(in); } finally { c.disconnect(); }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static byte[] toPng(Bitmap b) {
        int max = 400;
        if (b.getWidth() > max || b.getHeight() > max) {
            float f = (float) max / Math.max(b.getWidth(), b.getHeight());
            b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * f)), Math.max(1, Math.round(b.getHeight() * f)), true);
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.PNG, 100, o);
        return o.toByteArray();
    }

    /** 32x32 ARGB, big-endian, 4096 bytes: decoded here so Minecraft (which may lack java.desktop) can use it directly. */
    private static byte[] toCover(Bitmap b) {
        Bitmap sm = Bitmap.createScaledBitmap(b, 32, 32, true);
        int[] px = new int[32 * 32];
        sm.getPixels(px, 0, 32, 0, 0, 32, 32);
        byte[] out = new byte[px.length * 4];
        for (int i = 0; i < px.length; i++) {
            out[i * 4] = (byte) (px[i] >>> 24); out[i * 4 + 1] = (byte) (px[i] >>> 16);
            out[i * 4 + 2] = (byte) (px[i] >>> 8); out[i * 4 + 3] = (byte) px[i];
        }
        return out;
    }

    private static byte[] coverFor(String key) {
        return key.equals(lastArtKey) ? lastCover : new byte[0];
    }

    private static byte[] artFor(String key) {
        return key.equals(lastArtKey) ? lastArt : new byte[0];
    }

    static boolean control(String action) {
        MediaController c = live.controller;
        if (c == null) c = pick().controller;      // cold start only
        if (c == null) return false;
        MediaController.TransportControls t = c.getTransportControls();
        switch (action == null ? "" : action) {
            case "play" -> t.play();
            case "pause" -> t.pause();
            case "next" -> t.skipToNext();
            case "previous" -> t.skipToPrevious();
            case "play_pause" -> { if (live.playing) t.pause(); else t.play(); }
            default -> { return false; }
        }
        return true;   // the session's callback then pushes the new state to the game within milliseconds
    }

    // ------------------------------------------------------------------ helpers

    private static String first(String... v) {
        for (String s : v) if (s != null && !s.trim().isEmpty()) return s;
        return null;
    }

    static String q(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2).append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> { if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch)); else sb.append(ch); }
            }
        }
        return sb.append('"').toString();
    }

    static List<String> describe() {
        List<String> l = new ArrayList<>();
        l.add("Bridge server: " + (running() ? "RUNNING and answering on 127.0.0.1:" + PORT
            : V4.listening() ? "bound on 127.0.0.1:" + PORT + " but the self-test has not passed yet (" + V4.selfInfo + ")"
            : "NOT running - bind failed: " + (V4.error.isEmpty() ? "not started yet" : V4.error)));
        l.add("IPv6 ::1: " + (V6.listening() ? "bound (" + V6.selfInfo + ")" : "not bound (" + V6.error + ")"));
        return l;
    }
}
