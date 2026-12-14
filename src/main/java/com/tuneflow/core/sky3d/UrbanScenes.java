package com.tuneflow.core.sky3d;

import static com.tuneflow.core.sky3d.SceneUtil.*;
import static com.tuneflow.core.sky3d.SkyKit.*;

/** Built / digital looks: synthwave, neon city, hologram grid, code rain, inferno. */
final class UrbanScenes {
    private UrbanScenes() {}

    static final SkyScene3D SYNTHWAVE = scene("synthwave", (e, c) -> {
        base(e, c, 0.50f, c.n(40, 80, 140), 0.003f, 23);
        float[] d = new float[3];
        dir(0f, 11f, d);
        float dist = c.R * 0.9f, r = c.R * 0.15f;
        if (c.visible(d[0], d[1], d[2], 0.5f)) {
            face(e, d[0], d[1], d[2], dist);
            halo(e, r * 2.2f, c.l1, 0.4f * c.vis, 4, c.n(14, 20, 28));
            // retro sun: horizontal slats whose gaps widen towards the bottom (real quads, a flat sun is part of the design)
            int slats = c.n(8, 11, 14);
            for (int k = 0; k < slats; k++) {
                float f0 = (float) k / slats, f1 = (float) (k + 1) / slats;
                float gap = (k > 2 ? 0.1f + 0.5f * f0 : 0f) * (1f / slats);
                float y0 = r - 2 * r * f1 + gap * r, y1 = r - 2 * r * f0;
                if (y1 <= y0) continue;
                float w0 = (float) Math.sqrt(Math.max(0, r * r - y0 * y0)), w1 = (float) Math.sqrt(Math.max(0, r * r - y1 * y1));
                e.quad(-w0, y0, 0, w0, y0, 0, w1, y1, 0, -w1, y1, 0, al(mix(0xFFFFE84A, c.l2, f0 + 0.1f), c.vis), true);
            }
            e.pop();
        }
        int mnt = c.n(14, 22, 34);
        for (int i = 0; i < mnt; i++) {                               // mountain silhouettes ring
            dir(360f * i / mnt + 8f * h(i, 1061), 0, d);
            if (!c.visible(d[0], 0.1f, d[2], 0.2f)) continue;
            float dd = c.R * (0.9f + 0.08f * h(i, 1063));
            e.push().translate(d[0] * dd, c.R * 0.01f, d[2] * dd);
            pyramid(e, c.R * (0.04f + 0.05f * h(i, 1065)), c.R * (0.03f + 0.07f * h(i, 1067)), al(0xFF1A0838, 0.95f * c.vis), false);
            e.pop();
        }
    });

    static final SkyScene3D NEON_CITY = scene("neon_city", (e, c) -> {
        base(e, c, 0.40f, c.n(30, 60, 100), 0.003f, 24);
        float[] d = new float[3];
        int n = c.n(24, 40, 62);
        for (int i = 0; i < n; i++) {
            float az = 360f * i / n + 4f * h(i, 1071);
            dir(az, 0, d);
            if (!c.visible(d[0], 0.1f, d[2], 0.25f)) continue;
            float dist = c.R * (0.84f + 0.12f * h(i, 1073)), w = c.R * (0.018f + 0.02f * h(i, 1075)), hgt = c.R * (0.04f + 0.14f * h(i, 1077));
            face(e, d[0], 0, d[2], dist);
            e.box(0, hgt / 2, -w, w, hgt / 2, w, al(0xFF0B0720, 0.95f * c.vis), false);
            int wins = c.n(0, 4, 8);
            for (int k = 0; k < wins; k++) {
                float fy = hgt * (0.12f + 0.8f * h(i * 13 + k, 1079)), fx = (h(i * 17 + k, 1081) - 0.5f) * w * 1.5f;
                float on = h(i * 5 + k, 1083) > 0.35f ? 1f : 0.15f + 0.1f * sin(c.t * 2 + i + k);
                e.sq(fx, fy, 0.01f, c.R * 0.0028f, al(h(i + k, 1085) > 0.5f ? c.l1 : c.l2, 0.9f * on * c.vis), true);
            }
            e.sq(0, hgt + c.R * 0.004f, 0.01f, c.R * 0.003f, al(0xFFFF3A3A, (0.5f + 0.5f * sin(c.t * 3 + i)) * c.vis), true);
            e.pop();
        }
        for (int k = 0; k < c.n(2, 3, 4); k++) {                          // searchlights sweeping over the skyline
            double a = c.t * 0.4 * (k % 2 == 0 ? 1 : -1) + k * 2.1;
            dir(360f * k / 4f, 0, d);
            float dist = c.R * 0.86f;
            float tx = d[0] * dist + (float) Math.cos(a) * c.R * 0.25f, tz = d[2] * dist + (float) Math.sin(a) * c.R * 0.25f;
            for (int s = 0; s < 3; s++) {
                float f0 = s / 3f, f1 = (s + 1) / 3f;
                e.line(d[0] * dist + (tx - d[0] * dist) * f0, c.R * 0.05f + c.R * 0.55f * f0, d[2] * dist + (tz - d[2] * dist) * f0,
                       d[0] * dist + (tx - d[0] * dist) * f1, c.R * 0.05f + c.R * 0.55f * f1, d[2] * dist + (tz - d[2] * dist) * f1,
                       c.R * (0.004f + 0.006f * f1), al(k % 2 == 0 ? c.l1 : c.l2, (0.5f - 0.3f * f0) * c.vis), true);
            }
        }
        weather(e, c);
    });

    static final SkyScene3D HOLOGRID = scene("hologrid", (e, c) -> {
        base(e, c, 0.30f, c.n(40, 80, 140), 0.003f, 25);
        int rings = c.n(3, 4, 6), segs = c.n(14, 22, 32), mer = c.n(8, 12, 18), msteps = c.n(4, 5, 7);
        float R = c.R * 0.92f, th = c.R * 0.0035f;
        float[] d = new float[3];
        for (int r = 1; r <= rings; r++) {                                   // latitude rings
            float el = 80f * r / (rings + 0.5f), cl = cos(Math.toRadians(el)), sl = sin(Math.toRadians(el));
            for (int s = 0; s < segs; s++) {
                float a0 = TAU * s / segs, a1 = TAU * (s + 1) / segs;
                if (!c.visible(cos(a0), 0.4f, sin(a0), 0.4f)) continue;
                e.line(R * cl * cos(a0), R * sl, R * cl * sin(a0), R * cl * cos(a1), R * sl, R * cl * sin(a1), th, al(c.l1, 0.55f * c.vis), true);
            }
        }
        for (int m = 0; m < mer; m++) {                                      // meridians
            float a = TAU * m / mer;
            if (!c.visible(cos(a), 0.4f, sin(a), 0.4f)) continue;
            for (int s = 0; s < msteps; s++) {
                float e0 = 8f + 82f * s / msteps, e1 = 8f + 82f * (s + 1) / msteps;
                e.line(R * cos(Math.toRadians(e0)) * cos(a), R * sin(Math.toRadians(e0)), R * cos(Math.toRadians(e0)) * sin(a),
                       R * cos(Math.toRadians(e1)) * cos(a), R * sin(Math.toRadians(e1)), R * cos(Math.toRadians(e1)) * sin(a), th, al(c.l2, 0.45f * c.vis), true);
            }
        }
        float scan = (float) ((c.t * 0.12) % 1.0);                           // scan line sweeping up the dome
        float el = 8f + 78f * scan;
        for (int s = 0; s < segs; s++) {
            float a0 = TAU * s / segs, a1 = TAU * (s + 1) / segs;
            if (!c.visible(cos(a0), 0.4f, sin(a0), 0.4f)) continue;
            e.line(R * 0.99f * cos(Math.toRadians(el)) * cos(a0), R * 0.99f * sin(Math.toRadians(el)), R * 0.99f * cos(Math.toRadians(el)) * sin(a0),
                   R * 0.99f * cos(Math.toRadians(el)) * cos(a1), R * 0.99f * sin(Math.toRadians(el)), R * 0.99f * cos(Math.toRadians(el)) * sin(a1), th * 2.2f, al(0xFFFFFFFF, (1f - scan) * 0.8f * c.vis), true);
        }
    });

    static final SkyScene3D MATRIX = scene("matrix", (e, c) -> {
        dome(e, c, 0.30f * c.vis);
        int cols = c.n(14, 24, 40), glyphs = c.n(6, 9, 12);
        float[] d = new float[3];
        for (int i = 0; i < cols; i++) {
            dir(360f * h(i, 1091), 0, d);
            float dist = c.R * (0.3f + 0.65f * h(i, 1093));
            if (!c.visible(d[0], 0.3f, d[2], 0.2f)) continue;
            float top = c.R * (0.45f + 0.3f * h(i, 1095)), len = c.R * 0.3f;
            float head = (float) ((c.t * (0.15 + 0.25 * h(i, 1097)) + h(i, 1099)) % 1.0);
            float s = c.R * 0.007f * (0.6f + 0.6f * (1f - dist / c.R));
            for (int g = 0; g < glyphs; g++) {
                float f = (float) g / glyphs;
                float y = top - (head + f * 0.35f) % 1.0f * len * 1.6f;
                int col = g == 0 ? 0xFFD8FFE6 : mix(c.l1, 0xFF053018, f);
                e.cube(d[0] * dist, y, d[2] * dist, s, al(col, (1f - f) * c.vis), true);
            }
        }
    });

    static final SkyScene3D INFERNO = scene("inferno", (e, c) -> {
        base(e, c, 0.50f, c.n(0, 25, 50), 0.003f, 26);
        float[] d = new float[3], d2 = new float[3];
        for (int k = 0; k < c.n(3, 5, 7); k++) {                              // glowing lava veins cracking across the sky
            dir(360f * h(k, 1111), 18f + 30f * h(k, 1113), d);
            dir(360f * h(k, 1111) + 40f + 30f * h(k, 1115), 40f + 30f * h(k, 1117), d2);
            float dist = c.R * (0.55f + 0.4f * h(k, 1119));
            if (!c.visible(d[0], d[1], d[2], 0.8f)) continue;
            bolt(e, d[0] * dist, d[1] * dist, d[2] * dist, d2[0] * dist, d2[1] * dist, d2[2] * dist, c.n(5, 7, 10), dist * 0.12f, c.R * 0.006f,
                al(mix(c.l1, c.l2, 0.5f + 0.5f * sin(c.t + k)), (0.6f + 0.3f * sin(c.t * 1.5 + k * 2)) * c.vis), 1120 + k, c.t * 0.3);
        }
        for (int i = 0; i < c.n(6, 10, 16); i++) {                            // floating molten rocks
            dir(360f * h(i, 1131), 12f + 55f * h(i, 1133), d);
            float dist = c.R * (0.35f + 0.6f * h(i, 1135)), s = c.R * (0.012f + 0.03f * h(i, 1137));
            if (!c.visible(d[0], d[1], d[2], s / dist + 0.1f)) continue;
            e.push().translate(d[0] * dist, d[1] * dist + 1.2f * sin(c.t * 0.6 + i), d[2] * dist).rotY((float) (c.t * 12 + i * 33));
            e.sphere(s, 3, c.n(5, 6, 8), 0xFF1E0806, false);
            e.sphere(s * 1.08f, 3, c.n(5, 6, 8), al(c.l1, (0.35f + 0.3f * sin(c.t + i)) * c.vis), true);
            e.pop();
        }
        weather(e, c);
    });
}
