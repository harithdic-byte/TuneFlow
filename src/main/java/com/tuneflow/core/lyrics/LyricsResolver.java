package com.tuneflow.core.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Lyrics lookup against LRCLIB (https://lrclib.net, free, no key). Takes the HTTP transport as a parameter so it
 * can be tested offline. Every candidate is verified by {@link TrackMatcher}; nothing is ever guessed.
 *
 * Result kinds: SYNCED (timestamps trusted), PLAIN (right song, no usable timestamps - must NOT be shown as synced),
 * INSTRUMENTAL, NONE. Network failures are thrown as IOException so the caller can retry instead of caching "none".
 */
public final class LyricsResolver {
    private LyricsResolver() {}

    public interface Http {
        /** Body of a 200 reply; null for 404 / any other HTTP status; IOException when the network itself failed. */
        String get(String url) throws IOException;
    }

    public enum Kind { SYNCED, PLAIN, INSTRUMENTAL, NONE }

    public record Result(Kind kind, Lyrics synced, List<String> plain, String matched, String reason) {
        public static Result none(String reason) { return new Result(Kind.NONE, Lyrics.EMPTY, List.of(), "", reason); }
    }

    private static final String BASE = "https://lrclib.net/api/";

    public static Result resolve(Http http, String title, String artist, String album, long durationMs) throws IOException {
        if (title == null || title.isBlank()) return Result.none("no title");
        final long durSec = Math.max(0, durationMs / 1000);
        List<Cand> cands = new ArrayList<>();

        String q = "artist_name=" + enc(artist) + "&track_name=" + enc(title);
        if (album != null && !album.isBlank()) q += "&album_name=" + enc(album);
        if (durSec > 0) q += "&duration=" + durSec;
        collectOne(cands, http.get(BASE + "get?" + q));
        Cand best = pick(cands, title, artist, album, durSec);

        if (best == null || best.kind != Kind.SYNCED) {
            collectArray(cands, http.get(BASE + "search?track_name=" + enc(title) + "&artist_name=" + enc(artist)));
            best = pick(cands, title, artist, album, durSec);
        }
        if (best == null || best.kind == Kind.NONE) {
            String free = ((artist == null ? "" : artist) + " " + title).trim();
            collectArray(cands, http.get(BASE + "search?q=" + enc(free)));
            best = pick(cands, title, artist, album, durSec);
        }
        if (best == null) return Result.none("no matching song on LRCLIB");
        return switch (best.kind) {
            case SYNCED -> new Result(Kind.SYNCED, best.synced, List.of(), best.label, "");
            case PLAIN -> new Result(Kind.PLAIN, Lyrics.EMPTY, best.plain, best.label,
                best.timingRejected ? "timestamps belong to a different version (duration differs)" : "provider has no timestamps");
            case INSTRUMENTAL -> new Result(Kind.INSTRUMENTAL, Lyrics.EMPTY, List.of(), best.label, "instrumental");
            default -> Result.none("matching song has no lyrics");
        };
    }

    private static final class Cand {
        Kind kind; Lyrics synced = Lyrics.EMPTY; List<String> plain = List.of(); double score; String label = ""; boolean timingRejected;
        String t, a, al; double dur; String syncedRaw, plainRaw; boolean instrumental;
    }

    private static void collectOne(List<Cand> out, String body) {
        if (body == null) return;
        try {
            JsonElement r = JsonParser.parseString(body);
            if (r.isJsonObject()) add(out, r.getAsJsonObject());
        } catch (RuntimeException ignored) { /* malformed JSON: treat as no candidate */ }
    }

    private static void collectArray(List<Cand> out, String body) {
        if (body == null) return;
        try {
            JsonElement r = JsonParser.parseString(body);
            if (!r.isJsonArray()) return;
            JsonArray a = r.getAsJsonArray();
            for (JsonElement e : a) if (e.isJsonObject()) add(out, e.getAsJsonObject());
        } catch (RuntimeException ignored) { }
    }

    private static void add(List<Cand> out, JsonObject o) {
        Cand c = new Cand();
        c.t = str(o, "trackName"); if (c.t.isEmpty()) c.t = str(o, "name");
        c.a = str(o, "artistName"); c.al = str(o, "albumName");
        c.dur = o.has("duration") && o.get("duration").isJsonPrimitive() ? o.get("duration").getAsDouble() : 0;
        c.syncedRaw = str(o, "syncedLyrics"); c.plainRaw = str(o, "plainLyrics");
        c.instrumental = o.has("instrumental") && o.get("instrumental").isJsonPrimitive() && o.get("instrumental").getAsBoolean();
        out.add(c);
    }

    private static String str(JsonObject o, String k) {
        JsonElement e = o.get(k);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    private static Cand pick(List<Cand> cands, String title, String artist, String album, long durSec) {
        Cand best = null;
        for (Cand c : cands) {
            TrackMatcher.Match m = TrackMatcher.match(title, artist, album, durSec, c.t, c.a, c.al, c.dur);
            if (m.verdict() == TrackMatcher.Verdict.REJECT) continue;
            Lyrics syn = m.verdict() == TrackMatcher.Verdict.SYNC_OK ? LrcParser.parse(c.syncedRaw) : Lyrics.EMPTY;
            List<String> plain = LrcParser.parsePlain(c.plainRaw.isBlank() ? c.syncedRaw : c.plainRaw);
            c.label = (c.a.isBlank() ? "" : c.a + " - ") + c.t;
            c.score = m.score();
            if (!syn.isEmpty()) { c.kind = Kind.SYNCED; c.synced = syn; c.score += 100; }
            else if (!plain.isEmpty()) {
                c.kind = Kind.PLAIN; c.plain = plain; c.score += 50;
                c.timingRejected = m.verdict() == TrackMatcher.Verdict.TEXT_ONLY && !c.syncedRaw.isBlank();
            }
            else if (c.instrumental) { c.kind = Kind.INSTRUMENTAL; c.score += 10; }
            else { c.kind = Kind.NONE; }
            if (best == null || c.score > best.score) best = c;
        }
        return best;
    }

    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
