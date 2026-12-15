package com.tuneflow.core.media;

/**
 * Turns the raw outcome of every request to the companion into an honest link state and decides what the game shows.
 * <ul>
 *   <li>A transient failure (timeout, reset) does NOT make the song vanish: the last good snapshot is held for
 *       {@link #GRACE_MS} while the state is RECONNECTING. Only a real outage (grace over) shows DISCONNECTED.</li>
 *   <li>The link state (CONNECTED...) is separate from the play state (IDLE / PLAYING / PAUSED): a paused or idle
 *       source is a healthy connection.</li>
 *   <li>Answers older than the newest one already applied (same companion run) are dropped.</li>
 * </ul>
 * Pure logic, unit-tested; the caller supplies the clock so tests are deterministic.
 */
public final class LinkMonitor {
    public enum Fail { NONE, REFUSED, TIMEOUT, RESET, BAD_DATA, HTTP, OTHER }

    public static final long GRACE_MS = 8000;
    public static final int CONNECTING_TRIES = 3;
    public static final int ERROR_AFTER = 4;

    private LinkState link = LinkState.CONNECTING;
    private PlayState play = PlayState.IDLE;
    private TrackSnapshot held;                 // last good snapshot with a track (for the grace period)
    private long lastOkMs, lastFailMs, firstFailMs;
    private int failures, everConnected;
    private long okCount, failCount, reconnects, outages, staleDropped;
    private String lastError = "", lastReason = "";
    private Fail lastFail = Fail.NONE;
    private long bootId, lastSeq;

    public synchronized LinkState link() { return link; }
    public synchronized PlayState play() { return play; }
    public synchronized long okCount() { return okCount; }
    public synchronized long failCount() { return failCount; }
    public synchronized long reconnects() { return reconnects; }
    public synchronized long outages() { return outages; }
    public synchronized long staleDropped() { return staleDropped; }
    public synchronized int consecutiveFailures() { return failures; }
    public synchronized String lastError() { return lastError; }
    public synchronized String lastReason() { return lastReason; }
    public synchronized Fail lastFail() { return lastFail; }
    public synchronized long lastOkMs() { return lastOkMs; }
    public synchronized long lastFailMs() { return lastFailMs; }

    /** True while the game is showing a held (not freshly confirmed) snapshot. */
    public synchronized boolean holding(long nowMs) { return failures > 0 && held != null && nowMs - lastOkMs < GRACE_MS; }

    /** A valid answer arrived from the companion (even "nothing playing"). Returns what the game should use. */
    public synchronized TrackSnapshot onAnswer(TrackSnapshot t, long nowMs) {
        if (t == null) return onFailure(Fail.BAD_DATA, "empty reply", nowMs);
        if (t.boot != 0 && t.boot != bootId) { bootId = t.boot; lastSeq = 0; }      // companion restarted: new counter
        if (t.seq > 0 && t.seq < lastSeq) {                                          // an older answer after a newer one
            staleDropped++;
            return held != null ? held : t;
        }
        if (t.seq > 0) lastSeq = t.seq;
        boolean wasDown = failures > 0 || link == LinkState.CONNECTING && everConnected > 0;
        if (failures > 0 && everConnected > 0) reconnects++;
        failures = 0; lastFail = Fail.NONE; lastError = "";
        lastOkMs = nowMs; okCount++; everConnected++;
        lastReason = t.reason == null ? "" : t.reason;
        if (t.hasTrack()) {
            play = t.isPlaying() ? PlayState.PLAYING : PlayState.PAUSED;
            link = LinkState.CONNECTED;
            held = t;
        } else {
            play = PlayState.IDLE;
            held = null;
            link = "notification_access_missing".equals(t.reason) || Boolean.FALSE.equals(t.notificationAccess)
                ? LinkState.PERMISSION_REQUIRED : LinkState.CONNECTED;
        }
        return t;
    }

    /** The request itself failed. Returns what the game should use now (the held song during the grace period). */
    public synchronized TrackSnapshot onFailure(Fail kind, String error, long nowMs) {
        if (failures == 0) firstFailMs = nowMs;
        failures++; failCount++; lastFailMs = nowMs; lastFail = kind; lastError = error == null ? "" : error;
        boolean wasUp = everConnected > 0;
        boolean within = held != null && nowMs - lastOkMs < GRACE_MS;
        if (!wasUp) {
            link = failures >= CONNECTING_TRIES ? LinkState.DISCONNECTED : LinkState.CONNECTING;
        } else if (within || nowMs - lastOkMs < GRACE_MS) {
            link = LinkState.RECONNECTING;
        } else {
            if (link != LinkState.DISCONNECTED && link != LinkState.ERROR) outages++;
            link = (kind == Fail.BAD_DATA || kind == Fail.HTTP) && failures >= ERROR_AFTER ? LinkState.ERROR : LinkState.DISCONNECTED;
        }
        if (within) return held;
        play = PlayState.IDLE;
        held = null;
        return TrackSnapshot.disconnected();
    }

    /** One-line honest summary for diagnostics. */
    public synchronized String summary(long nowMs) {
        String ago = lastOkMs == 0 ? "never" : ((nowMs - lastOkMs) / 1000) + " s ago";
        return link + " / " + play + " (ok " + okCount + ", failed " + failCount + ", last ok " + ago + ", reconnects " + reconnects + ", outages " + outages + ")";
    }
}
