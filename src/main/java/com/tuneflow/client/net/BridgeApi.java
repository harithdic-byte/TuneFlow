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

    private BridgeApi() {}

    public static TrackSnapshot readNowPlaying() {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) URI.create(BASE + "/now-playing").toURL().openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(350);
            c.setReadTimeout(700);
            c.setRequestProperty("Accept", "application/json");
            if (c.getResponseCode() != 200) return TrackSnapshot.disconnected();
            try (var in = c.getInputStream()) {
                String body = new String(in.readNBytes(256 * 1024), StandardCharsets.UTF_8);
                TrackSnapshot t = GSON.fromJson(body, TrackSnapshot.class);
                if (t == null) return TrackSnapshot.disconnected();
                if (t.artUrl != null && t.artUrl.startsWith("/")) t.artUrl = BASE + t.artUrl; // bridge-relative art
                return t;
            }
        } catch (Exception | LinkageError e) {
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
                c = (HttpURLConnection) URI.create(BASE + "/control?action=" + action).toURL().openConnection();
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
