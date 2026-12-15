package com.tuneflow.core.media;

/**
 * One reading of "what is playing". Field names match the JSON served by the Android bridge
 * ({@code GET /now-playing}) so Gson can fill it directly. Unknown/missing fields are fine.
 */
public final class TrackSnapshot {
    public boolean connected;
    public String title;
    public String artist;
    public String album;
    public String packageName;
    public String state;
    public long positionMs;
    public long durationMs;
    /** Optional (added in 0.2): http(s) URL of the cover image. Spotify/bridge can fill this later. */
    public String artUrl;
    /** Bridge-relative raw 32x32 ARGB cover (4096 bytes); preferred because it needs no image decoder in the game JVM. */
    public String coverUrl;
    /** Optional diagnostic from the Android companion when nothing can be read (e.g. notification_access_missing, no_media_session). */
    public String reason;
    /** Companion-reported separate stages (null = old companion). */
    public Boolean notificationAccess;
    public int sessions;
    /** Change counter of the companion (protocol 2). 0 = old companion without push support. */
    public long seq;
    /** Companion run id (protocol 2.1): a different value means the companion restarted and seq began again. */
    public long boot;
    /** Playback speed reported by the companion (1 = normal). 0/absent = 1. */
    public float speed;
    /** Wall-clock ms (epoch) when the companion saw the media event / when it sent this answer (same device clock). */
    public long evAt, sentAt;
    /** Wall-clock ms when the game received this answer (filled by the game, never serialized). */
    public transient long recvAt;

    public float playbackSpeed() { return speed > 0.05f && speed < 4f ? speed : 1f; }

    public String displayTitle() {
        return title == null || title.isBlank() ? "No track playing" : title;
    }

    public String displayArtist() {
        return artist == null || artist.isBlank() ? "" : artist;
    }

    public boolean isPlaying() {
        if (state == null) return false;
        String s = state.toLowerCase();
        return s.contains("play") && !s.contains("pause");
    }

    public boolean hasTrack() {
        return connected && title != null && !title.isBlank();
    }

    /** Identity of the song (not of its progress). Empty when nothing is playing. */
    public String key() {
        if (!hasTrack()) return "";
        return (title + "|" + (artist == null ? "" : artist) + "|" + (album == null ? "" : album)).toLowerCase();
    }

    public String sourceLabel() {
        String p = packageName == null ? "" : packageName.toLowerCase();
        if (p.contains("spotify")) return "SPOTIFY";
        if (p.contains("chrome")) return "CHROME";
        if (p.isEmpty()) return "MEDIA";
        return "ANDROID MEDIA";
    }

    public static TrackSnapshot disconnected() {
        TrackSnapshot t = new TrackSnapshot();
        t.connected = false;
        return t;
    }

    /** Demo track used by the settings preview so the HUD can be tuned without a phone connected. */
    public static TrackSnapshot demo(long positionMs) {
        TrackSnapshot t = new TrackSnapshot();
        t.connected = true;
        t.title = "Midnight Skyline";
        t.artist = "TuneFlow Demo";
        t.album = "Preview";
        t.packageName = "demo";
        t.state = "playing";
        t.durationMs = 214_000;
        t.positionMs = positionMs % t.durationMs;
        return t;
    }
}
