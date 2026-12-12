package com.tuneflow.core.perf;

import com.tuneflow.core.settings.TuneFlowSettings;

/**
 * Keeps the mod cheap on slow machines (and launchers that run with little RAM / weak GPUs).
 * In AUTO mode it watches the frame rate and steps the effect level down quickly, up slowly.
 */
public final class PerfGovernor {
    public enum Level {
        FULL(16, 4, 10, 80, true, true),
        REDUCED(12, 3, 6, 40, true, true),
        LITE(8, 2, 4, 0, false, false);

        public final int coverRes;
        public final int auroraStrips;      // strips per aurora band (soft edge quality)
        public final int eqBars;
        public final int maxStars;
        public final boolean glow;
        public final boolean skyOverlay;

        Level(int coverRes, int bands, int eqBars, int maxStars, boolean glow, boolean skyOverlay) {
            this.coverRes = coverRes; this.auroraStrips = bands; this.eqBars = eqBars;
            this.maxStars = maxStars; this.glow = glow; this.skyOverlay = skyOverlay;
        }
    }

    private Level level = Level.FULL;
    private float emaDt = 1f / 60f;
    private float lowTime;
    private float highTime;

    /** Feed the real frame delta (seconds) once per rendered frame. */
    public void frame(float dt) {
        if (dt <= 0f || dt > 1f) return; // ignore pauses / first frame
        emaDt += (dt - emaDt) * 0.05f;
        float fps = 1f / emaDt;
        if (fps < 38f) { lowTime += dt; highTime = 0f; }
        else if (fps > 80f) { highTime += dt; lowTime = 0f; }
        else { lowTime = Math.max(0f, lowTime - dt); highTime = Math.max(0f, highTime - dt); }

        if (lowTime > 3f && level != Level.LITE) {
            level = level == Level.FULL ? Level.REDUCED : Level.LITE;
            lowTime = 0f;
        } else if (highTime > 12f && level != Level.FULL) {
            level = level == Level.LITE ? Level.REDUCED : Level.FULL;
            highTime = 0f;
        }
    }

    public Level level(TuneFlowSettings.PerfMode mode) {
        return switch (mode) {
            case QUALITY -> Level.FULL;
            case BALANCED -> Level.REDUCED;
            case PERFORMANCE -> Level.LITE;
            case AUTO -> level;
        };
    }

    public float fps() { return 1f / Math.max(emaDt, 1e-4f); }
}
