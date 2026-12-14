package com.tuneflow.core.media;

/**
 * Decides how the game talks to the companion: how long to ask the bridge to hold a request (long-poll) and how long to
 * wait before the next one. Pure logic so the real scheduling is unit-tested and benchmarked offline.
 */
public final class PollPlanner {
    /** How long the companion may hold a request when nothing changes (also the heartbeat that refreshes the position). */
    public static final long WAIT_MS = 4000;
    /** Never hammer the bridge: minimum spacing between two requests when it answers instantly. */
    public static final long MIN_SPACING_MS = 25;
    public static final long MAX_BACKOFF_MS = 600;

    private int failures;

    /** Wait to request from the companion (0 = answer immediately). */
    public long waitMs(boolean pushCapable, boolean webApiFallbackActive) {
        return pushCapable && !webApiFallbackActive ? WAIT_MS : 0;
    }

    /** Delay before the next request. */
    public long delayAfter(boolean transportOk, boolean pushCapable, long baseIntervalMs) {
        if (!transportOk) {
            failures++;
            return Math.min(MAX_BACKOFF_MS, 250L * failures);   // 250, 500, 600 ...: reconnect quickly, never spin
        }
        failures = 0;
        return pushCapable ? MIN_SPACING_MS : Math.max(MIN_SPACING_MS, baseIntervalMs);
    }

    public int failures() { return failures; }
}
