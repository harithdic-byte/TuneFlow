package com.tuneflow.client.net;

import com.tuneflow.core.lyrics.LyricsResolver;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.TrackSnapshot;

import java.io.IOException;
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

    private static final String UA = "TuneFlow/0.8 (Minecraft Fabric mod; https://github.com/harithdic-byte/TuneFlow)";
    private static final long RETRY_MS = 15_000;
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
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

    private LyricsService() {}

    public static State state() { return state; }
    /** Synced lines only (empty unless the timestamps are trustworthy). */
    public static Lyrics current() { return state.synced(); }
    public static Status status() { return state.status(); }
    public static String reason() { return state.reason(); }

    /** Called from the poller for every reading; cheap when nothing changed. */
    public static void requestFor(TrackSnapshot t) {
        if (t == null || !t.hasTrack()) {
            requestedKey = "";
            state = State.of("", Status.IDLE, "");
            return;
        }
        final String key = t.key();
        long now = System.currentTimeMillis();
        if (key.equals(requestedKey)) {
            // same song: only retry after a network failure
            if (state.status() == Status.OFFLINE && !inFlight && now - lastAttemptMs >= RETRY_MS) start(t, key);
            return;
        }
        requestedKey = key;
        State cached;
        synchronized (CACHE) { cached = CACHE.get(key); }
        if (cached != null) { state = cached; return; }
        state = State.of(key, Status.LOADING, "");   // previous song's lyrics are gone immediately
        start(t, key);
    }

    private static void start(TrackSnapshot t, String key) {
        final String title = t.title, artist = t.artist == null ? "" : t.artist, album = t.album == null ? "" : t.album;
        final long dur = t.durationMs;
        inFlight = true;
        lastAttemptMs = System.currentTimeMillis();
        try {
            WORKER.execute(() -> {
                State out;
                try {
                    LyricsResolver.Result r = LyricsResolver.resolve(LyricsService::get, title, artist, album, dur);
                    out = switch (r.kind()) {
                        case SYNCED -> new State(key, Status.READY, r.synced(), List.of(), "", r.matched());
                        case PLAIN -> new State(key, Status.UNSYNCED, Lyrics.EMPTY, r.plain(), r.reason(), r.matched());
                        case INSTRUMENTAL -> State.of(key, Status.INSTRUMENTAL, "instrumental");
                        case NONE -> State.of(key, Status.NONE, r.reason());
                    };
                    synchronized (CACHE) { CACHE.put(key, out); }
                } catch (IOException | RuntimeException | LinkageError e) {
                    out = State.of(key, Status.OFFLINE, String.valueOf(e.getMessage())); // not cached: retried later
                }
                inFlight = false;
                if (key.equals(requestedKey)) state = out; // the user may have skipped the song meanwhile
            });
        } catch (RuntimeException e) { inFlight = false; }
    }

    private static String get(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setRequestMethod("GET");
            c.setConnectTimeout(5000);
            c.setReadTimeout(8000);
            c.setRequestProperty("User-Agent", UA);
            int code = c.getResponseCode();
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
}
