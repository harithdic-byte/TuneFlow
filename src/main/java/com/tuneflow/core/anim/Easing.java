package com.tuneflow.core.anim;

/** Pure easing helpers. Every function maps t in [0,1] to roughly [0,1] (back/elastic may overshoot). */
public final class Easing {
    private Easing() {}

    public static float clamp01(float t) { return t < 0f ? 0f : (t > 1f ? 1f : t); }

    public static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    public static float smoothstep(float edge0, float edge1, float x) {
        if (edge0 == edge1) return x < edge0 ? 0f : 1f;
        float t = clamp01((x - edge0) / (edge1 - edge0));
        return t * t * (3f - 2f * t);
    }

    public static float linear(float t) { return clamp01(t); }

    public static float inCubic(float t) { t = clamp01(t); return t * t * t; }

    public static float outCubic(float t) { t = clamp01(t); float u = 1f - t; return 1f - u * u * u; }

    public static float inOutCubic(float t) {
        t = clamp01(t);
        return t < 0.5f ? 4f * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 3) / 2f;
    }

    public static float outQuint(float t) { t = clamp01(t); float u = 1f - t; return 1f - u * u * u * u * u; }

    public static float inOutQuint(float t) {
        t = clamp01(t);
        return t < 0.5f ? 16f * t * t * t * t * t : 1f - (float) Math.pow(-2f * t + 2f, 5) / 2f;
    }

    public static float outExpo(float t) { t = clamp01(t); return t >= 1f ? 1f : 1f - (float) Math.pow(2.0, -10.0 * t); }

    /** Gentle overshoot. {@code s} around 1.0 - 1.7 is subtle, 2.5+ is bouncy. */
    public static float outBack(float t, float s) {
        t = clamp01(t);
        float c3 = s + 1f;
        float u = t - 1f;
        return 1f + c3 * u * u * u + s * u * u;
    }

    public static float outBack(float t) { return outBack(t, 1.4f); }

    /** Frame-rate independent exponential smoothing. rate ~ 8 (slow) to 30 (snappy). */
    public static float damp(float current, float target, float rate, float dt) {
        return current + (target - current) * (1f - (float) Math.exp(-rate * Math.max(0f, dt)));
    }

    public enum Curve {
        LINEAR, OUT_CUBIC, IN_OUT_CUBIC, OUT_QUINT, OUT_EXPO, OUT_BACK;

        public float apply(float t) {
            return switch (this) {
                case LINEAR -> linear(t);
                case OUT_CUBIC -> outCubic(t);
                case IN_OUT_CUBIC -> inOutCubic(t);
                case OUT_QUINT -> outQuint(t);
                case OUT_EXPO -> outExpo(t);
                case OUT_BACK -> outBack(t);
            };
        }
    }
}
