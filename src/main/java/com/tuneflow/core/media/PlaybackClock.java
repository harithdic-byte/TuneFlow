package com.tuneflow.core.media;

/**
 * Smooth playback position between 1-second polls. While playing it extrapolates with the local
 * clock; each new reading gently corrects drift (or snaps on a seek / new track).
 */
public final class PlaybackClock {
    private long basePosMs;
    private long baseNanos;
    private long durationMs;
    private boolean playing;
    private float speed = 1f;
    private boolean has;
    private String key = "";

    public void update(TrackSnapshot t, long nowNanos) {
        if (t == null || !t.hasTrack()) { has = false; playing = false; key = ""; return; }
        boolean newTrack = !t.key().equals(key);
        long predicted = positionMs(nowNanos);
        boolean playChanged = has && playing != t.isPlaying();
        durationMs = Math.max(0, t.durationMs);
        if (!has || newTrack || playChanged || Math.abs(t.positionMs - predicted) > 1500) {
            basePosMs = t.positionMs;
        } else {
            // Soft correction: move 35% of the error so the bar never visibly jerks.
            basePosMs = predicted + Math.round((t.positionMs - predicted) * 0.35);
        }
        baseNanos = nowNanos;
        playing = t.isPlaying();
        speed = t.playbackSpeed();
        key = t.key();
        has = true;
    }

    public long positionMs(long nowNanos) {
        if (!has) return 0;
        long pos = basePosMs;
        if (playing) pos += Math.round((nowNanos - baseNanos) / 1_000_000.0 * speed);
        if (pos < 0) pos = 0;
        if (durationMs > 0 && pos > durationMs) pos = durationMs;
        return pos;
    }

    public float fraction(long nowNanos) {
        if (!has || durationMs <= 0) return 0f;
        return Math.min(1f, Math.max(0f, positionMs(nowNanos) / (float) durationMs));
    }

    public long durationMs() { return durationMs; }
}
