package com.tuneflow.client.net;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tuneflow.core.lyrics.LrcParser;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.TrackSnapshot;

import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Fetches synced lyrics from LRCLIB (same source as 0.1), caches them, and never blocks the render thread. */
public final class LyricsService {
    public enum Status { IDLE, LOADING, READY, NONE }

    private static final String UA = "TuneFlow/0.2 Minecraft-Fabric";
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TuneFlow-Lyrics");
        t.setDaemon(true);
        return t;
    });
    private static final Map<String, Lyrics> CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Lyrics> e) { return size() > 40; }
    };

    private static volatile Lyrics current = Lyrics.EMPTY;
    private static volatile Status status = Status.IDLE;
    private static volatile String requestedKey = "";

    private LyricsService() {}

    public static Lyrics current() { return current; }
    public static Status status() { return status; }

    public static void requestFor(TrackSnapshot t) {
        if (t == null || !t.hasTrack()) {
            requestedKey = "";
            current = Lyrics.EMPTY;
            status = Status.IDLE;
            return;
        }
        String key = t.key();
        if (key.equals(requestedKey)) return;
        requestedKey = key;

        Lyrics cached;
        synchronized (CACHE) { cached = CACHE.get(key); }
        if (cached != null) {
            current = cached;
            status = cached.isEmpty() ? Status.NONE : Status.READY;
            return;
        }
        current = Lyrics.EMPTY;
        status = Status.LOADING;
        final String title = t.title, artist = t.artist == null ? "" : t.artist, album = t.album == null ? "" : t.album;
        final long durSec = Math.max(0, t.durationMs / 1000);
        WORKER.execute(() -> {
            Lyrics result = Lyrics.EMPTY;
            try {
                result = fetch(title, artist, album, durSec);
                if (result.isEmpty()) result = search(title, artist);
            } catch (Exception | LinkageError ignored) { /* offline or blocked: show "no lyrics" */ }
            synchronized (CACHE) { CACHE.put(key, result); }
            if (key.equals(requestedKey)) { // the user may have skipped the song meanwhile
                current = result;
                status = result.isEmpty() ? Status.NONE : Status.READY;
            }
        });
    }

    private static Lyrics fetch(String title, String artist, String album, long durSec) throws Exception {
        String q = "artist_name=" + enc(artist) + "&track_name=" + enc(title);
        if (!album.isBlank()) q += "&album_name=" + enc(album);
        if (durSec > 0) q += "&duration=" + durSec;
        String body = get("https://lrclib.net/api/get?" + q);
        if (body == null) return Lyrics.EMPTY;
        return fromObject(JsonParser.parseString(body).getAsJsonObject());
    }

    /** Fallback when the exact match fails (e.g. the phone reports a slightly different album/duration). */
    private static Lyrics search(String title, String artist) throws Exception {
        String body = get("https://lrclib.net/api/search?track_name=" + enc(title) + "&artist_name=" + enc(artist));
        if (body == null) return Lyrics.EMPTY;
        JsonElement root = JsonParser.parseString(body);
        if (!root.isJsonArray()) return Lyrics.EMPTY;
        JsonArray arr = root.getAsJsonArray();
        for (JsonElement e : arr) {
            if (!e.isJsonObject()) continue;
            Lyrics l = fromObject(e.getAsJsonObject());
            if (!l.isEmpty()) return l;
        }
        return Lyrics.EMPTY;
    }

    private static Lyrics fromObject(JsonObject o) {
        if (o.has("syncedLyrics") && !o.get("syncedLyrics").isJsonNull()) {
            return LrcParser.parse(o.get("syncedLyrics").getAsString());
        }
        return Lyrics.EMPTY;
    }

    private static String get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) URI.create(url).toURL().openConnection();
        try {
            c.setRequestMethod("GET");
            c.setConnectTimeout(4000);
            c.setReadTimeout(6000);
            c.setRequestProperty("User-Agent", UA);
            if (c.getResponseCode() != 200) return null;
            try (var in = c.getInputStream()) {
                return new String(in.readNBytes(2 * 1024 * 1024), StandardCharsets.UTF_8);
            }
        } finally {
            c.disconnect();
        }
    }

    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
