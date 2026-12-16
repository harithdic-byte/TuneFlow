package com.tuneflow.core.lyrics;

/**
 * Animation clock of the floating lyrics. Pure logic, no Minecraft types.
 * - A new track key resets everything (no stale animation survives a song change).
 * - A new current line starts a transition (raw 0..1, eased by the Smoothness setting).
 * - Pausing freezes time and transition when freezeOnPause is on; resuming continues from the same state.
 */
public final class LyricsAnim {
    public String key = "";
    public int idx = Integer.MIN_VALUE;
    public double time;        // seconds of animation time (already multiplied by Animation Speed)
    public double raw = 1;     // transition progress 0..1 (1 = settled)
    public double dtEff;       // animation-time step of the last update (0 while frozen)
    public int resets;

    public void update(String trackKey, int curIdx, boolean playing, double dtSec, LyricsConfig c) {
        if (dtSec < 0 || Double.isNaN(dtSec)) dtSec = 0;
        if (dtSec > 0.25) dtSec = 0.25;                       // tab-out / lag spike must not fast-forward motion
        String k = trackKey == null ? "" : trackKey;
        if (!k.equals(key)) { key = k; idx = curIdx; time = 0; raw = 1; dtEff = 0; resets++; return; }
        boolean run = c.animEnabled && (playing || !c.freezeOnPause);
        double speed = Math.max(0.0, c.animSpeed);
        dtEff = run ? dtSec * speed : 0;
        if (curIdx != idx) {
            idx = curIdx;
            raw = (c.animEnabled && c.transitionMs > 0) ? 0 : 1;
        }
        if (!c.animEnabled) { raw = 1; time = 0; dtEff = 0; return; }
        time += dtEff;
        if (raw < 1) raw = Math.min(1, raw + (c.transitionMs <= 0 ? 1 : dtEff / (c.transitionMs / 1000.0)));
    }

    /** Eased transition 0..1: Smoothness blends linear (0) into smootherstep (1). */
    public float eased(LyricsConfig c) {
        double x = Math.max(0, Math.min(1, raw));
        double s = x * x * x * (x * (x * 6 - 15) + 10);
        double m = Math.max(0, Math.min(1, c.smoothness));
        return (float) (x + (s - x) * m);
    }
}
