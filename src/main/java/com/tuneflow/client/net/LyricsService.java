package com.tuneflow.client.net;

import com.tuneflow.core.lyrics.LyricsResolver;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.TrackSnapshot;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Real lyrics for the playing track. Source: LRCLIB (internet needed, no key). Lookup and strict song matching live in
 * core ({@link LyricsResolver}); this class only does the HTTP, the cache and the state shown by the HUD.
 * Nothing here ever blocks the render thread, and lyrics of a previous song are dropped the instant the track changes.
 */
public final class LyricsService {
    public enum Status { IDLE, LOADING, READY, UNSYNCED, INSTRUMENTAL, NONE, OFFLINE }

    /** Immutable state for one track key. */
    public record State(String key, Status status, Lyrics synced, List<String> plain, String reason, String matched) {
        static State of(String key, Status s, String reason) { return new State(key, s, Lyrics.EMPTY, List.of(), reason, ""); }
    }

    private static final String UA = "TuneFlow/0.8.3 (Minecraft Fabric mod; https://github.com/harithdic-byte/TuneFlow)";
    private static final long RETRY_MS = 15_000, NONE_TTL_MS = 24L * 3600_000L;
    private static final int DISK_MAX = 200;
    /** Two workers: a stale request can never hold up the new song's request (and it is cancelled anyway). */
    private static final ExecutorService WORKER = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "TuneFlow-Lyrics");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, State> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, State> e) { return size() > 40; }
    };

    private static volatile State state = State.of("", Status.IDLE, "");
    private static volatile String requestedKey = "";
    private static volatile long lastAttemptMs = 0;
    private static volatile boolean inFlight = false;
    private static volatile Path diskDir;
    private static volatile com.tuneflow.core.lyrics.LyricsConfig cfg = new com.tuneflow.core.lyrics.LyricsConfig();
    private static volatile String readyKey = "", shownKey = "";
    private static volatile long readyAt;

    private LyricsService() {}

    public static void init(Path configDir, com.tuneflow.core.lyrics.LyricsConfig c) {
        cfg = c;
        diskDir = configDir.resolve("tuneflow-lyrics-cache");
    }

    public static State state() { return state; }
    /** Synced lines only (empty unless the timestamps are trustworthy). */
    public static Lyrics current() { return state.synced(); }
    public static Status status() { return state.status(); }
    public static String reason() { return state.reason(); }

    /** Render thread, once per frame: records how long ready lyrics took to appear on screen (first frame after READY). */
    public static void noteShown() {
        String k = readyKey;
        if (!k.isEmpty() && !k.equals(shownKey)) {
            shownKey = k;
            LinkHub.LATENCY.record("lyrics: ready->screen", System.currentTimeMillis() - readyAt);
        }
    }

    private static void markReady(String key) { readyAt = System.currentTimeMillis(); readyKey = key; }

    /** Called from the poller for every reading; cheap when nothing changed. */
    public static void requestFor(TrackSnapshot t) {
        if (t == null || !t.hasTrack() || isAd(t)) {
            requestedKey = "";
            if (state.status() != Status.IDLE) state = State.of("", Status.IDLE, "");
            return;
        }
        final String key = t.key();
        long now = System.currentTimeMillis();
        if (key.equals(requestedKey)) {
            // same song: only retry after a network failure
            if (state.status() == Status.OFFLINE && !inFlight && now - lastAttemptMs >= RETRY_MS) start(t, key);
            return;
        }
        requestedKey = key;                          // from here on every older request is cancelled (see get())
        State cached;
        synchronized (CACHE) { cached = CACHE.get(key); }
        if (cached == null && cfg.cacheOnDisk) {
            cached = readDisk(key);
            if (cached != null) synchronized (CACHE) { CACHE.put(key, cached); }
        }
        if (cached != null) { state = cached; markReady(key); return; }
        state = State.of(key, Status.LOADING, "");   // previous song's lyrics are gone immediately
        if (t.recvAt > 0) LinkHub.LATENCY.record("lyrics: track->request", System.currentTimeMillis() - t.recvAt);
        start(t, key);
    }

    private static boolean isAd(TrackSnapshot t) {
        String ti = t.title == null ? "" : t.title.trim();
        return ti.equalsIgnoreCase("Advertisement") || ti.equalsIgnoreCase("Spotify") && (t.artist == null || t.artist.isBlank());
    }

    private static void start(TrackSnapshot t, String key) {
        final String title = t.title, artist = t.artist == null ? "" : t.artist, album = t.album == null ? "" : t.album;
        final long dur = t.durationMs;
        inFlight = true;
        lastAttemptMs = System.currentTimeMillis();
        try {
            WORKER.execute(() -> {
                final long t0 = System.currentTimeMillis();
                State out;
                boolean cancelled = false;
                try {
                    LyricsResolver.Result r = LyricsResolver.resolve(url -> get(url, key), title, artist, album, dur);
                    out = switch (r.kind()) {
                        case SYNCED -> new State(key, Status.READY, r.synced(), List.of(), "", r.matched());
                        case PLAIN -> new State(key, Status.UNSYNCED, Lyrics.EMPTY, r.plain(), r.reason(), r.matched());
                        case INSTRUMENTAL -> State.of(key, Status.INSTRUMENTAL, "instrumental");
                        case NONE -> State.of(key, Status.NONE, r.reason());
                    };
                    synchronized (CACHE) { CACHE.put(key, out); }
                    if (cfg.cacheOnDisk) writeDisk(key, out);
                } catch (InterruptedIOException e) {
                    cancelled = true; out = null;               // the song changed: drop silently, never cache, never show
                } catch (IOException | RuntimeException | LinkageError e) {
                    out = State.of(key, Status.OFFLINE, String.valueOf(e.getMessage())); // not cached: retried later
                }
                if (key.equals(requestedKey)) inFlight = false;
                if (cancelled) return;
                LinkHub.LATENCY.record("lyrics: network fetch", System.currentTimeMillis() - t0);
                if (key.equals(requestedKey)) {
                    state = out;
                    if (out.status() == Status.READY || out.status() == Status.UNSYNCED) markReady(key);
                }
            });
        } catch (RuntimeException e) { inFlight = false; }
    }

    private static String get(String url, String key) throws IOException {
        if (!key.equals(requestedKey)) throw new InterruptedIOException("song changed");
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setRequestMethod("GET");
            c.setConnectTimeout(4000);
            c.setReadTimeout(6000);
            c.setRequestProperty("User-Agent", UA);
            int code = c.getResponseCode();
            if (!key.equals(requestedKey)) throw new InterruptedIOException("song changed");
            if (code == 404) return null;
            if (code != 200) {
                if (code == 429 || code >= 500) throw new IOException("LRCLIB HTTP " + code);
                return null;
            }
            try (var in = c.getInputStream()) {
                return new String(in.readNBytes(2 * 1024 * 1024), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    // ------------------------------------------------------------------ disk cache (bounded, plain text, never trusted blindly)

    private static Path fileFor(String key) {
        try {
            byte[] h = java.security.MessageDigest.getInstance("SHA-1").digest(key.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return diskDir.resolve(sb + ".txt");
        } catch (Exception e) { return null; }
    }

    static void writeDisk(String key, State st) {
        try {
            Path f = fileFor(key);
            if (f == null || diskDir == null) return;
            Files.createDirectories(diskDir);
            StringBuilder sb = new StringBuilder();
            sb.append(st.status().name()).append('\n').append(oneLine(st.reason())).append('\n').append(oneLine(st.matched())).append('\n');
            if (st.status() == Status.READY) {
                for (int i = 0; i < st.synced().size(); i++) sb.append(st.synced().get(i).timeMs()).append('\t').append(oneLine(st.synced().get(i).text())).append('\n');
            } else if (st.status() == Status.UNSYNCED) {
                for (String l : st.plain()) sb.append(oneLine(l)).append('\n');
            }
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, sb.toString(), StandardCharsets.UTF_8);
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            trimDisk();
        } catch (Exception ignored) { /* the cache is an optimisation only */ }
    }

    static State readDisk(String key) {
        try {
            Path f = fileFor(key);
            if (f == null || diskDir == null || !Files.exists(f)) return null;
            List<String> ls = Files.readAllLines(f, StandardCharsets.UTF_8);
            if (ls.size() < 3) return null;
            Status st = Status.valueOf(ls.get(0));
            if (st == Status.NONE && System.currentTimeMillis() - Files.getLastModifiedTime(f).toMillis() > NONE_TTL_MS) return null;
            String reason = ls.get(1), matched = ls.get(2);
            switch (st) {
                case READY -> {
                    List<Lyrics.Line> lines = new ArrayList<>();
                    for (int i = 3; i < ls.size(); i++) {
                        int tab = ls.get(i).indexOf('\t');
                        if (tab > 0) lines.add(new Lyrics.Line(Long.parseLong(ls.get(i).substring(0, tab)), ls.get(i).substring(tab + 1)));
                    }
                    if (lines.isEmpty()) return null;
                    return new State(key, st, new Lyrics(lines), List.of(), reason, matched);
                }
                case UNSYNCED -> { return new State(key, st, Lyrics.EMPTY, new ArrayList<>(ls.subList(3, ls.size())), reason, matched); }
                case INSTRUMENTAL, NONE -> { return new State(key, st, Lyrics.EMPTY, List.of(), reason, matched); }
                default -> { return null; }
            }
        } catch (Exception e) { return null; }
    }

    private static String oneLine(String s) { return s == null ? "" : s.replace('\n', ' ').replace('\r', ' '); }

    private static void trimDisk() throws IOException {
        try (var st = Files.list(diskDir)) {
            List<Path> all = st.filter(p -> p.toString().endsWith(".txt")).sorted((a, b) -> {
                try { return Files.getLastModifiedTime(a).compareTo(Files.getLastModifiedTime(b)); } catch (IOException e) { return 0; }
            }).toList();
            for (int i = 0; i < all.size() - DISK_MAX; i++) Files.deleteIfExists(all.get(i));
        }
    }

    /** Advanced settings: forget everything cached (memory and disk). */
    public static int clearCache() {
        int n = 0;
        synchronized (CACHE) { n = CACHE.size(); CACHE.clear(); }
        try (var st = Files.list(diskDir)) { for (Path p : st.toList()) { Files.deleteIfExists(p); n++; } } catch (Exception ignored) { }
        requestedKey = ""; state = State.of("", Status.IDLE, "");
        return n;
    }
}
