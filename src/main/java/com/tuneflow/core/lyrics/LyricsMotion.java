package com.tuneflow.core.lyrics;

/** Per-line offsets of the 12 floating styles. All amplitudes are bounded; intensity 0 means no motion. */
public final class LyricsMotion {
    private LyricsMotion() {}

    /** dx/dy/dz in blocks (viewer right / up / toward the viewer), rotations in degrees, scale and alpha multipliers. */
    public static final class Mo {
        public float dx, dy, dz, rx, ry, rz, sc = 1f, al = 1f;
        void clamp() {
            dx = c(dx, 1.2f); dy = c(dy, 1.2f); dz = c(dz, 2.5f);
            rx = c(rx, 70f); ry = c(ry, 80f); rz = c(rz, 40f);
            sc = Math.max(0.5f, Math.min(1.6f, sc)); al = Math.max(0f, Math.min(1f, al));
        }
        private static float c(float v, float m) { return Float.isFinite(v) ? Math.max(-m, Math.min(m, v)) : 0f; }
    }

    private static float dirX(LyricsConfig.Dir d) { return d == LyricsConfig.Dir.LEFT ? -1 : d == LyricsConfig.Dir.RIGHT ? 1 : 0; }
    private static float dirY(LyricsConfig.Dir d) { return d == LyricsConfig.Dir.UP ? 1 : d == LyricsConfig.Dir.DOWN ? -1 : 0; }

    /**
     * @param cur   true for the line that is currently being sung
     * @param u     fractional slot of the line relative to the current one
     * @param prog  karaoke progress of the current line, 0..1
     * @param phase per-line phase so neighbours do not move in lock-step
     */
    public static Mo eval(LyricsConfig c, LyricsAnim a, boolean cur, float u, float prog, float phase) {
        Mo m = new Mo();
        if (!c.animEnabled || c.intensity <= 0f) return m;
        float I = c.intensity, fh = c.floatHeight, A = c.swayAngle;
        float t = (float) (a.time * Math.max(0, c.floatSpeed));
        float e = a.eased(c), w = 1f - e;
        float rt = (float) Math.max(0, Math.min(1, a.raw));
        float sgn = c.rotDir == LyricsConfig.Spin.COUNTER ? -1f : 1f;
        float dX = dirX(c.motionDir), dY = dirY(c.motionDir);
        switch (c.motion) {
            case FLOATING -> floating(m, t, phase, fh, A, I, 1f);
            case SMOOTH_RISE -> {
                floating(m, t, phase, fh, A, I, 0.4f);
                if (cur) { m.dx -= dX * w * 0.45f * I; m.dy -= dY * w * 0.45f * I; m.al = 0.35f + 0.65f * e; }
            }
            case SOFT_WAVE -> {
                m.dy = (float) Math.sin(t * 2.0 + u * 1.2) * fh * 1.4f * I;
                m.dz = (float) Math.sin(t * 1.4 + u) * fh * 0.8f * I * c.depthMove;
                m.rz = (float) Math.cos(t * 2.0 + u * 1.2) * A * 0.2f * I;
            }
            case CINEMATIC_DRIFT -> {
                m.dx = (float) Math.sin(t * 0.45) * 0.28f * I;
                m.dz = (float) Math.sin(t * 0.3 + 1.0) * 0.25f * I * c.depthMove;
                m.ry = (float) Math.sin(t * 0.4) * A * 0.8f * I;
                m.dy = (float) Math.sin(t * 0.25) * fh * 0.5f * I;
            }
            case ROTATION_3D -> {
                m.ry = (float) Math.sin(t * 1.1 + phase) * A * I;
                m.rx = (float) Math.sin(t * 0.8 + phase * 0.5) * A * 0.25f * I;
                if (cur) { m.ry += sgn * w * 55f * I; m.al = 0.4f + 0.6f * e; }
            }
            case DEPTH_TRANSITION -> {
                if (cur) { m.dz = -w * c.depthMove * 1.4f * I; m.al = 1f - 0.6f * w; m.sc = 1f - 0.12f * w * I; }
            }
            case FADE -> { if (cur) m.al = 0.15f + 0.85f * e; }
            case SMOOTH_SCALE -> {
                if (cur) m.sc = 1f - 0.28f * w * I + (float) Math.sin(t * 1.6) * 0.02f * I;
                else m.sc = 1f + (float) Math.sin(t * 1.6 + phase) * 0.01f * I;
            }
            case GENTLE_BOUNCE -> {
                if (cur) m.dy = -0.25f * I * (float) (Math.exp(-4.0 * rt) * Math.cos(8.0 * rt));
            }
            case KARAOKE_MOTION -> {
                if (cur) {
                    float s = (float) Math.sin(Math.PI * Math.max(0, Math.min(1, prog)));
                    m.sc = 1f + 0.07f * I * s;
                    m.dy = fh * 0.8f * I * s;
                    m.dz = 0.08f * I * s * c.depthMove;
                }
            }
            case MINIMAL_3D -> {
                m.ry = (float) Math.sin(t * 0.8) * A * 0.35f * I;
                m.rx = (float) Math.sin(t * 0.6) * A * 0.15f * I;
            }
            case CUSTOM -> {
                Mo f = new Mo(); floating(f, t, phase, fh, A, I, 1f);
                float sw = (float) Math.sin(t * 0.9 + phase) * A * I;
                float dp = (float) Math.sin(t * 0.7 + phase) * 0.25f * I * c.depthMove;
                float pu = cur ? (float) Math.sin(Math.PI * Math.max(0, Math.min(1, prog))) : 0f;
                m.dx = f.dx * c.cFloat; m.dy = f.dy * c.cFloat + 0.06f * pu * c.cPulse * I; m.rz = f.rz * c.cFloat;
                m.ry = sw * c.cSway; m.rx = sw * 0.25f * c.cSway;
                m.dz = dp * c.cDepth + 0.08f * pu * c.cPulse * I;
                m.sc = 1f + 0.07f * I * pu * c.cPulse;
            }
        }
        m.clamp();
        return m;
    }

    private static void floating(Mo m, float t, float phase, float fh, float A, float I, float k) {
        m.dy += (float) Math.sin(t * 2.2 + phase) * fh * I * k;
        m.dx += (float) Math.sin(t * 1.5 + phase * 1.3) * fh * 0.5f * I * k;
        m.rz += (float) Math.sin(t * 1.3 + phase) * A * 0.15f * I * k;
        m.ry += (float) Math.sin(t * 1.0 + phase * 0.7) * A * 0.3f * I * k;
    }
}
