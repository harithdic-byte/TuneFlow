package com.tuneflow.core.color;

/** ARGB int helpers (Minecraft's colour format). */
public final class Argb {
    private Argb() {}

    public static int a(int c) { return c >>> 24; }
    public static int r(int c) { return (c >> 16) & 0xFF; }
    public static int g(int c) { return (c >> 8) & 0xFF; }
    public static int b(int c) { return c & 0xFF; }

    public static int of(int a, int r, int g, int b) {
        return (clamp8(a) << 24) | (clamp8(r) << 16) | (clamp8(g) << 8) | clamp8(b);
    }

    public static int opaque(int c) { return c | 0xFF000000; }

    public static int withAlpha(int c, int alpha) { return (clamp8(alpha) << 24) | (c & 0x00FFFFFF); }

    /** Multiplies the alpha channel by f (0..1). */
    public static int mulAlpha(int c, float f) {
        int na = Math.round(a(c) * Math.max(0f, Math.min(1f, f)));
        return (na << 24) | (c & 0x00FFFFFF);
    }

    public static int mulRgb(int c, float f) {
        return of(a(c), Math.round(r(c) * f), Math.round(g(c) * f), Math.round(b(c) * f));
    }

    public static int lerp(int c1, int c2, float t) {
        t = t < 0f ? 0f : (t > 1f ? 1f : t);
        return of(
            Math.round(a(c1) + (a(c2) - a(c1)) * t),
            Math.round(r(c1) + (r(c2) - r(c1)) * t),
            Math.round(g(c1) + (g(c2) - g(c1)) * t),
            Math.round(b(c1) + (b(c2) - b(c1)) * t));
    }

    public static float luminance(int c) {
        return (0.2126f * r(c) + 0.7152f * g(c) + 0.0722f * b(c)) / 255f;
    }

    /** Returns {h in [0,1), s, v}. */
    public static float[] toHsv(int c) {
        float r = r(c) / 255f, g = g(c) / 255f, b = b(c) / 255f;
        float max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
        float d = max - min;
        float h;
        if (d < 1e-6f) h = 0f;
        else if (max == r) h = ((g - b) / d) % 6f;
        else if (max == g) h = (b - r) / d + 2f;
        else h = (r - g) / d + 4f;
        h /= 6f;
        if (h < 0f) h += 1f;
        return new float[] { h, max <= 0f ? 0f : d / max, max };
    }

    public static int fromHsv(float h, float s, float v) {
        h = h - (float) Math.floor(h);
        s = Math.max(0f, Math.min(1f, s));
        v = Math.max(0f, Math.min(1f, v));
        float c = v * s;
        float x = c * (1f - Math.abs((h * 6f) % 2f - 1f));
        float m = v - c;
        float r, g, b;
        int sector = (int) (h * 6f) % 6;
        switch (sector) {
            case 0 -> { r = c; g = x; b = 0; }
            case 1 -> { r = x; g = c; b = 0; }
            case 2 -> { r = 0; g = c; b = x; }
            case 3 -> { r = 0; g = x; b = c; }
            case 4 -> { r = x; g = 0; b = c; }
            default -> { r = c; g = 0; b = x; }
        }
        return of(255, Math.round((r + m) * 255f), Math.round((g + m) * 255f), Math.round((b + m) * 255f));
    }

    /** Makes a colour readable as an accent on dark glass (keeps hue; raises saturation/value floors). */
    public static int vibrant(int c, float minS, float minV) {
        float[] hsv = toHsv(c);
        float s = hsv[1] < 0.08f ? hsv[1] : Math.max(hsv[1], minS); // keep true greys grey
        return fromHsv(hsv[0], s, Math.max(hsv[2], minV));
    }

    public static int parseHex(String s, int fallback) {
        if (s == null) return fallback;
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        try {
            if (t.length() == 6) return 0xFF000000 | Integer.parseInt(t, 16);
            if (t.length() == 8) return (int) Long.parseLong(t, 16);
        } catch (NumberFormatException ignored) { }
        return fallback;
    }

    public static String toHex(int c) { return String.format("#%06X", c & 0xFFFFFF); }

    private static int clamp8(int v) { return v < 0 ? 0 : (v > 255 ? 255 : v); }
}
