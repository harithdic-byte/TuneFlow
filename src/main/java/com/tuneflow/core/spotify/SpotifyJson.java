package com.tuneflow.core.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tuneflow.core.media.TrackSnapshot;

/** Pure parsing of Spotify Web API responses into TrackSnapshot / token data. */
public final class SpotifyJson {
    private SpotifyJson() {}

    public static final class Token {
        public String access, refresh;
        public long expiresAtMs;
    }

    /** Body of GET /v1/me/player (or /currently-playing). Null when nothing is playing / not parseable. */
    public static TrackSnapshot parsePlayer(String body, long nowMs) {
        try {
            if (body == null || body.isBlank()) return null;
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            JsonElement itemEl = o.get("item");
            if (itemEl == null || !itemEl.isJsonObject()) return null;
            JsonObject item = itemEl.getAsJsonObject();
            TrackSnapshot t = new TrackSnapshot();
            t.connected = true;
            t.title = str(item, "name");
            t.durationMs = lng(item, "duration_ms");
            t.positionMs = lng(o, "progress_ms");
            boolean playing = o.has("is_playing") && o.get("is_playing").getAsBoolean();
            t.state = playing ? "playing" : "paused";
            t.packageName = "com.spotify.web";
            JsonArray artists = item.has("artists") && item.get("artists").isJsonArray() ? item.getAsJsonArray("artists") : new JsonArray();
            StringBuilder sb = new StringBuilder();
            for (JsonElement a : artists) {
                if (!a.isJsonObject()) continue;
                String n = str(a.getAsJsonObject(), "name");
                if (n == null) continue;
                if (sb.length() > 0) sb.append(", ");
                sb.append(n);
            }
            t.artist = sb.toString();
            if (item.has("album") && item.get("album").isJsonObject()) {
                JsonObject al = item.getAsJsonObject("album");
                t.album = str(al, "name");
                if (al.has("images") && al.get("images").isJsonArray() && al.getAsJsonArray("images").size() > 0) {
                    // prefer a mid-size image (>= 300px) to keep the download small
                    String best = null; int bestW = Integer.MAX_VALUE;
                    for (JsonElement im : al.getAsJsonArray("images")) {
                        JsonObject io = im.getAsJsonObject();
                        int w = io.has("width") && !io.get("width").isJsonNull() ? io.get("width").getAsInt() : 640;
                        if (w >= 300 && w < bestW) { bestW = w; best = str(io, "url"); }
                    }
                    if (best == null) best = str(al.getAsJsonArray("images").get(0).getAsJsonObject(), "url");
                    t.artUrl = best;
                }
            }
            return t.title == null || t.title.isBlank() ? null : t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static Token parseToken(String body, long nowMs, String previousRefresh) {
        try {
            JsonObject o = JsonParser.parseString(body).getAsJsonObject();
            if (!o.has("access_token")) return null;
            Token t = new Token();
            t.access = o.get("access_token").getAsString();
            t.refresh = o.has("refresh_token") ? o.get("refresh_token").getAsString() : previousRefresh;
            long sec = o.has("expires_in") ? o.get("expires_in").getAsLong() : 3600;
            t.expiresAtMs = nowMs + sec * 1000L - 30_000L; // refresh a little early
            return t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : null;
    }

    private static long lng(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0L;
    }
}
