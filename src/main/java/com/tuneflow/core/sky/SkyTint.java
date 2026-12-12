package com.tuneflow.core.sky;

/**
 * Hand-off between the render thread (which computes the tint) and the fog mixin (which applies it).
 * Plain volatile floats: no allocation, no locking, safe if the mixin never runs.
 */
public final class SkyTint {
    private SkyTint() {}

    public static volatile float r = 0.4f, g = 0.4f, b = 0.8f;
    /** 0 = untouched vanilla colour. */
    public static volatile float mix = 0f;

    /** Blends {r,g,b} (0..1) towards the tint colour in place. */
    public static void apply(float[] rgb) {
        float m = mix;
        if (m <= 0.001f || rgb == null || rgb.length < 3) return;
        rgb[0] += (r - rgb[0]) * m;
        rgb[1] += (g - rgb[1]) * m;
        rgb[2] += (b - rgb[2]) * m;
    }
}
