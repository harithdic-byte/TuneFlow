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

    private static volatile ServerSocket server;
    private static Context app;
    private static final ExecutorService POOL = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "TuneFlow-Bridge");
        t.setDaemon(true);
        return t;
    });
    private static volatile String lastArtKey = "";
    private static volatile byte[] lastArt = new byte[0];
    private static volatile byte[] lastCover = new byte[0];

    private Bridge() {}

    static synchronized void start(Context ctx) {
        app = ctx.getApplicationContext();
        if (server != null && !server.isClosed()) return;
        try {
            final ServerSocket ss = new ServerSocket(PORT, 16, InetAddress.getLoopbackAddress());
            server = ss;
            POOL.execute(() -> {
                while (!ss.isClosed()) {
                    try {
                        final Socket s = ss.accept();
                        POOL.execute(() -> handle(s));
                    } catch (Exception e) {
                        if (ss.isClosed()) break;
                    }
                }
            });
        } catch (Exception e) {
            server = null;
            lastError = e.getClass().getSimpleName() + ": " + e.getMessage();   // usually "Address already in use"
            // another instance (or a stale socket) holds the port: retry shortly instead of giving up for good
            POOL.execute(() -> {
                try { Thread.sleep(2000); } catch (InterruptedException ignored) { }
                if (app != null) start(app);
            });
        }
    }

    private static volatile String lastError = "";

    /** Connects to our own port exactly like the game does and reads /ping. */
    static String selfTest() {
        try (Socket so = new Socket()) {
            so.connect(new java.net.InetSocketAddress("127.0.0.1", PORT), 1500);
            so.setSoTimeout(2000);
            OutputStream o = so.getOutputStream();
            o.write("GET /ping HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            o.flush();
            InputStream in = so.getInputStream();
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] tmp = new byte[1024];
            for (int n; (n = in.read(tmp)) > 0; ) bo.write(tmp, 0, n);
            byte[] buf = bo.toByteArray();
            String r = new String(buf, StandardCharsets.UTF_8);
            return r.startsWith("HTTP/1.1 200") ? "OK, answered " + buf.length + " bytes" : "connected but unexpected reply: " + r.substring(0, Math.min(40, r.length()));
        } catch (Exception e) {
            return "FAILED " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    static boolean running() { return server != null && !server.isClosed(); }

    // ------------------------------------------------------------------ http

    private static void handle(Socket s) {
        try (Socket sock = s) {
            sock.setSoTimeout(3000);
            BufferedReader r = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII));
            String line = r.readLine();
            if (line == null) return;
            // Read the remaining request headers. Closing a socket with unread data makes Android/Linux send a TCP RST,
            // which made some HTTP clients (Java's HttpURLConnection in Minecraft) fail even though the answer was sent.
            for (String h = r.readLine(); h != null && !h.isEmpty(); h = r.readLine()) { /* skip */ }
            String[] parts = line.split(" ");
            String target = parts.length > 1 ? parts[1] : "/";
            String path = target, query = "";
            int q = target.indexOf('?');
            if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
            OutputStream out = sock.getOutputStream();
            switch (path) {
                case "/now-playing" -> send(out, 200, "application/json", snapshotJson().getBytes(StandardCharsets.UTF_8));
                case "/art" -> {
                    byte[] png = artFor(param(query, "k"));
                    if (png.length == 0) send(out, 404, "text/plain", "no art".getBytes(StandardCharsets.UTF_8));
                    else send(out, 200, "image/png", png);
                }
                case "/control" -> {
                    boolean ok = control(param(query, "action"));
                    send(out, ok ? 200 : 409, "application/json", ("{\"ok\":" + ok + "}").getBytes(StandardCharsets.UTF_8));
                }
                case "/cover" -> {
                    byte[] raw = coverFor(param(query, "k"));
                    if (raw.length == 0) send(out, 404, "text/plain", "no cover".getBytes(StandardCharsets.UTF_8));
                    else send(out, 200, "application/octet-stream", raw);
                }
                case "/", "/ping" -> send(out, 200, "application/json",
                    ("{\"ok\":true,\"app\":\"TuneFlow Companion\",\"port\":" + PORT + "}").getBytes(StandardCharsets.UTF_8));
                default -> send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8));
            }
            try { sock.shutdownOutput(); } catch (Exception ignored) { }
            try { while (sock.getInputStream().read() >= 0) { /* drain until the client closes */ } } catch (Exception ignored) { }
        } catch (Exception ignored) { }
    }

    private static void send(OutputStream out, int code, String type, byte[] body) throws Exception {
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\nContent-Type: " + type
            + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nAccess-Control-Allow-Origin: *\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII));
        out.write(body);
        out.flush();
    }

    private static String param(String query, String key) {
        for (String kv : query.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key)) {
                try { return URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception ex) { return ""; }
            }
        }
        return "";
    }

    // ------------------------------------------------------------------ media session

    /** Result of looking at the active sessions. */
    static final class Pick {
        MediaController controller;
        String reason = "";
    }

    static Pick pick() {
        Pick p = new Pick();
        try {
            MediaSessionManager msm = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            List<MediaController> list = msm.getActiveSessions(new ComponentName(app, MediaListenerService.class));
            if (list == null || list.isEmpty()) { p.reason = "no_media_session"; return p; }
            MediaController best = null;
            int bestScore = -1;
            for (MediaController c : list) {
                if (c.getMetadata() == null) continue;
                PlaybackState st = c.getPlaybackState();
                boolean playing = st != null && (st.getState() == PlaybackState.STATE_PLAYING || st.getState() == PlaybackState.STATE_BUFFERING);
                int score = (playing ? 2 : 0) + (SPOTIFY.equals(c.getPackageName()) ? 1 : 0);
                if (score > bestScore) { best = c; bestScore = score; }
            }
            if (best == null) p.reason = "no_media_session"; else p.controller = best;
        } catch (SecurityException e) {
            p.reason = "notification_access_missing";
        } catch (Exception e) {
            p.reason = "error_" + e.getClass().getSimpleName();
        }
        return p;
    }

    static String snapshotJson() {
        Pick p = pick();
        if (p.controller == null) {
            return "{\"connected\":false,\"reason\":" + q(p.reason) + "}";
        }
        MediaController c = p.controller;
        MediaMetadata md = c.getMetadata();
        PlaybackState ps = c.getPlaybackState();
        String title = first(md.getString(MediaMetadata.METADATA_KEY_TITLE), md.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE));
        String artist = first(md.getString(MediaMetadata.METADATA_KEY_ARTIST), md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST),
            md.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE));
        String album = md.getString(MediaMetadata.METADATA_KEY_ALBUM);
        long dur = Math.max(0, md.getLong(MediaMetadata.METADATA_KEY_DURATION));
        long pos = 0;
        String state = "paused";
        if (ps != null) {
            pos = Math.max(0, ps.getPosition());
            int st = ps.getState();
            boolean playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING || st == PlaybackState.STATE_CONNECTING;
            state = playing ? "playing" : "paused";
            if (st == PlaybackState.STATE_PLAYING && ps.getLastPositionUpdateTime() > 0) {
                pos += (long) ((SystemClock.elapsedRealtime() - ps.getLastPositionUpdateTime()) * ps.getPlaybackSpeed());
            }
        }
        if (dur > 0 && pos > dur) pos = dur;
        String key = Integer.toHexString((title + "|" + artist + "|" + album).hashCode());
        boolean hasArt = loadArt(key, md);
        StringBuilder sb = new StringBuilder(256);
        sb.append("{\"connected\":true,\"title\":").append(q(title)).append(",\"artist\":").append(q(artist))
            .append(",\"album\":").append(q(album)).append(",\"packageName\":").append(q(c.getPackageName()))
            .append(",\"state\":").append(q(state)).append(",\"positionMs\":").append(pos).append(",\"durationMs\":").append(dur);
        if (hasArt) sb.append(",\"artUrl\":").append(q("/art?k=" + key)).append(",\"coverUrl\":").append(q("/cover?k=" + key));
        return sb.append('}').toString();
    }

    /** Art is decoded in the background (a remote cover may take seconds) so /now-playing always answers instantly. */
    private static boolean loadArt(final String key, final MediaMetadata md) {
        if (key.equals(lastArtKey)) return lastArt.length > 0;
        lastArtKey = key;
        lastArt = new byte[0];
        lastCover = new byte[0];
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
            if (key.equals(lastArtKey)) { lastCover = cover; lastArt = png; }
        });
        return false;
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
        Pick p = pick();
        if (p.controller == null) return false;
        MediaController.TransportControls t = p.controller.getTransportControls();
        PlaybackState ps = p.controller.getPlaybackState();
        switch (action) {
            case "play" -> t.play();
            case "pause" -> t.pause();
            case "next" -> t.skipToNext();
            case "previous" -> t.skipToPrevious();
            case "play_pause" -> {
                boolean playing = ps != null && ps.getState() == PlaybackState.STATE_PLAYING;
                if (playing) t.pause(); else t.play();
            }
            default -> { return false; }
        }
        return true;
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
        l.add("Bridge server: " + (running() ? "running on 127.0.0.1:" + PORT : "NOT running" + (lastError.isEmpty() ? "" : " (" + lastError + ")")));
        return l;
    }
}
