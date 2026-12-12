package com.tuneflow.core.hud;

/** Horizontal scroll offset for text wider than its box: wait, glide, wait, snap back. */
public final class Marquee {
    private Marquee() {}

    private static final float PAUSE = 1.6f;   // seconds resting at each end
    private static final float SPEED = 24f;    // px per second

    /** Returns x offset (<= 0) to add to the text position. */
    public static float offset(float textW, float boxW, float seconds) {
        float overflow = textW - boxW;
        if (overflow <= 0.5f) return 0f;
        float travel = overflow / SPEED;
        float cycle = PAUSE + travel + PAUSE;
        float t = seconds % cycle;
        if (t < PAUSE) return 0f;
        if (t < PAUSE + travel) {
            float p = (t - PAUSE) / travel;
            float smooth = p * p * (3f - 2f * p);
            return -overflow * smooth;
        }
        return -overflow;
    }
}
