package com.tuneflow.core.sky3d;

import com.tuneflow.core.color.Argb;

import static com.tuneflow.core.sky3d.SceneUtil.*;
import static com.tuneflow.core.sky3d.SkyKit.*;

/** Magical / abstract looks: prism, silk, rift, crystal, plasma, kaleidoscope, watercolour, biolume, light pillars, fireworks. */
final class FantasyScenes {
    private FantasyScenes() {}

    private static final int[] RAINBOW = { 0xFFFF4A4A, 0xFFFF9A3C, 0xFFFFE84A, 0xFF5AFF7A, 0xFF4AC8FF, 0xFF6A6AFF, 0xFFC25AFF };

    static final SkyScene3D PRISM = scene("prism", (e, c) -> {
        base(e, c, 0.30f, c.n(60, 120, 200), 0.003f, 13);
        float[] d = new float[3];
        dir(330f, 40f, d);
        float dist = c.R * 0.72f, r = c.R * 0.06f;
        if (!c.visible(d[0], d[1], d[2], 0.9f)) return;
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist).rotY((float) (c.t * 22)).rotX(18f);
        e.diamond(r * 0.7f, r * 1.5f, r * 0.7f, al(mix(c.l1, 0xFFFFFFFF, 0.55f), 0.8f * c.vis), false);
        e.diamond(r * 0.45f, r * 1.0f, r * 0.45f, al(0xFFFFFFFF, 0.9f * c.vis), true);
        e.pop();
        // spectrum fan: seven long beams leaving the prism at different angles (rotating slowly)
        int n = c.n(4, 5, 7);
        for (int k = 0; k < n; k++) {
            float a = (float) (c.t * 0.25 + k * 0.17f) , ang = -0.5f + k * (1.0f / Math.max(1, n - 1));
            float ex = d[0] * dist + cos(a + ang) * c.R * 0.6f, ey = d[1] * dist - 0.15f * c.R + sin(ang * 2) * c.R * 0.12f, ez = d[2] * dist + sin(a + ang) * c.R * 0.6f;
            for (int s = 0; s < 3; s++) {
                float f0 = s / 3f, f1 = (s + 1) / 3f;
                e.line(d[0] * dist + (ex - d[0] * dist) * f0, d[1] * dist + (ey - d[1] * dist) * f0, d[2] * dist + (ez - d[2] * dist) * f0,
                       d[0] * dist + (ex - d[0] * dist) * f1, d[1] * dist + (ey - d[1] * dist) * f1, d[2] * dist + (ez - d[2] * dist) * f1,
                       c.R * (0.006f + 0.01f * f1), al(RAINBOW[k % 7], (0.7f - 0.4f * f0) * c.vis), true);
            }
        }
        face(e, d[0], d[1], d[2], dist * 0.98f);
        halo(e, r * 3f, mix(c.l1, c.l2, 0.5f), 0.35f * c.vis, 3, 16);
        e.pop();
    });

    static final SkyScene3D SILK = scene("silk", (e, c) -> {
        base(e, c, 0.30f, c.n(60, 120, 200), 0.003f, 14);
        int ribbons = c.n(3, 4, 5), N = c.n(14, 22, 32);
        float[] p0 = new float[3], p1 = new float[3];
        for (int r = 0; r < ribbons; r++) {
            float dist = c.R * (0.5f + 0.1f * r), baseAz = 70f * r - 90f + (float) c.t * (1.5f + r), baseEl = 14f + 10f * r;
            for (int i = 0; i < N; i++) {
                float f0 = (float) i / N, f1 = (float) (i + 1) / N;
                float az0 = baseAz + f0 * 120f, az1 = baseAz + f1 * 120f;
                float el0 = baseEl + 12f * sin(c.t * 0.5 + f0 * 5f + r * 2f), el1 = baseEl + 12f * sin(c.t * 0.5 + f1 * 5f + r * 2f);
                dir(az0, el0, p0); dir(az1, el1, p1);
                if (!c.visible(p0[0], p0[1], p0[2], 0.3f)) continue;
                float d0 = dist * (1f + 0.08f * sin(c.t * 0.4 + f0 * 7f + r)), d1 = dist * (1f + 0.08f * sin(c.t * 0.4 + f1 * 7f + r));
                float w0 = c.R * 0.03f * (0.4f + 0.6f * Math.abs(sin(c.t * 0.6 + f0 * 6f + r))), w1 = c.R * 0.03f * (0.4f + 0.6f * Math.abs(sin(c.t * 0.6 + f1 * 6f + r)));
                int col = al(mix(c.l1, c.l2, 0.5f + 0.5f * sin(f0 * 5f + r + c.t * 0.3)), (0.5f + 0.3f * sin(f0 * 9f)) * c.vis);
                e.quad(p0[0] * d0, p0[1] * d0 - w0, p0[2] * d0, p1[0] * d1, p1[1] * d1 - w1, p1[2] * d1,
                       p1[0] * d1, p1[1] * d1 + w1, p1[2] * d1, p0[0] * d0, p0[1] * d0 + w0, p0[2] * d0, col, true);
            }
        }
    });

    static final SkyScene3D RIFT = scene("rift", (e, c) -> {
        base(e, c, 0.30f, c.n(80, 150, 240), 0.003f, 15);
        float[] d = new float[3];
        dir(210f, 34f, d);
        float dist = c.R * 0.8f;
        if (!c.visible(d[0], d[1], d[2], 0.6f)) return;
        float pulse = 0.75f + 0.25f * sin(c.t * 2f) + 0.2f * c.beat;
        face(e, d[0], d[1], d[2], dist);
        halo(e, c.R * 0.18f, c.l1, 0.45f * c.vis, c.n(3, 4, 6), c.n(12, 18, 26));
        // the tear itself: a jagged vertical lens made of stacked quads that narrow towards the tips
        int seg = c.n(8, 12, 18);
        float H = c.R * 0.2f * pulse;
        for (int i = 0; i < seg; i++) {
            float f0 = (float) i / seg * 2 - 1, f1 = (float) (i + 1) / seg * 2 - 1;
            float w0 = c.R * 0.022f * (1 - f0 * f0) * (0.7f + 0.3f * h(i, 931)), w1 = c.R * 0.022f * (1 - f1 * f1) * (0.7f + 0.3f * h(i + 1, 931));
            float j0 = (h(i, 933) - 0.5f) * c.R * 0.02f, j1 = (h(i + 1, 933) - 0.5f) * c.R * 0.02f;
            e.quad(j0 - w0, f0 * H, 0, j0 + w0, f0 * H, 0, j1 + w1, f1 * H, 0, j1 - w1, f1 * H, 0, al(0xFFFFFFFF, 0.95f * c.vis), true);
        }
        // energy tendrils leaving the tear
        for (int k = 0; k < c.n(4, 6, 10); k++) {
            float a = h(k, 935) * TAU, len = c.R * (0.12f + 0.12f * h(k, 937));
            bolt(e, 0, (h(k, 939) - 0.5f) * H, 0, cos(a) * len, sin(a) * len * 0.8f, c.R * 0.02f * sin(a * 3), 5, len * 0.35f, c.R * 0.004f, al(k % 2 == 0 ? c.l1 : c.l2, 0.8f * c.vis), 940 + k, c.t);
        }
        e.pop();
        // debris orbiting in 3D: some pass in front of the tear, some behind
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
        for (int k = 0; k < c.n(5, 9, 14); k++) {
            double a = c.t * (0.25 + 0.2 * h(k, 941)) + k * 1.7, rr = c.R * (0.1f + 0.1f * h(k, 943));
            e.push().translate((float) (Math.cos(a) * rr), (float) (Math.sin(a * 0.6 + k) * rr * 0.5f), (float) (Math.sin(a) * rr)).rotY((float) (c.t * 60 + k * 40)).rotX((float) (c.t * 30 + k * 70));
            e.diamond(c.R * 0.012f, c.R * 0.02f, c.R * 0.012f, al(k % 2 == 0 ? c.l2 : c.l1, 0.85f * c.vis), true);
            e.pop();
        }
        e.pop();
    });

    static final SkyScene3D CRYSTAL = scene("crystal", (e, c) -> {
        base(e, c, 0.30f, c.n(60, 110, 180), 0.003f, 16);
        float[] d = new float[3];
        int n = c.n(10, 18, 28);
        for (int i = 0; i < n; i++) {
            dir(360f * h(i, 951), 12f + 55f * h(i, 953), d);
            float dist = c.R * (0.3f + 0.65f * h(i, 955)), s = c.R * (0.012f + 0.035f * h(i, 957));
            if (!c.visible(d[0], d[1], d[2], s / dist + 0.1f)) continue;
            e.push().translate(d[0] * dist, d[1] * dist + 1.5f * sin(c.t * 0.5 + i), d[2] * dist).rotY((float) (c.t * (14 + 20 * h(i, 959)) + i * 40)).rotX(12f * sin(c.t * 0.3 + i));
            e.diamond(s * 0.6f, s * 1.5f, s * 0.6f, al(mix(c.l1, c.l2, h(i, 961)), 0.55f * c.vis), false);
            e.diamond(s * 0.3f, s * 0.8f, s * 0.3f, al(mix(0xFFFFFFFF, c.l1, 0.3f), 0.9f * c.vis), true);
            e.pop();
        }
        for (int k = 0; k < c.n(3, 4, 6); k++) {                       // large spires standing on the horizon
            dir(40f + k * 55f, 3f, d);
            e.push().translate(d[0] * c.R * 0.92f, d[1] * c.R * 0.92f + c.R * 0.04f, d[2] * c.R * 0.92f);
            e.diamond(c.R * 0.018f, c.R * (0.07f + 0.03f * h(k, 963)), c.R * 0.018f, al(mix(c.l1, c.l2, 0.3f), 0.7f * c.vis), true);
            e.pop();
        }
    });

    static final SkyScene3D PLASMA = scene("plasma", (e, c) -> {
        base(e, c, 0.30f, c.n(60, 110, 180), 0.003f, 17);
        float[] d = new float[3];
        dir(100f, 22f, d);
        float dist = c.R * 0.75f, r = c.R * 0.07f;
        if (!c.visible(d[0], d[1], d[2], 0.7f)) return;
        float pulse = 0.85f + 0.15f * sin(c.t * 4f) + 0.2f * c.beat;
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
        e.sphere(r * 0.55f * pulse, c.n(4, 6, 8), c.n(8, 12, 16), al(0xFFFFFFFF, 0.95f * c.vis), true);
        e.sphere(r * pulse, c.n(4, 6, 8), c.n(8, 12, 16), al(c.l1, 0.35f * c.vis), true);
        e.sphere(r * 1.5f, c.n(4, 5, 7), c.n(8, 10, 14), al(c.l2, 0.12f * c.vis), true);
        for (int k = 0; k < c.n(5, 8, 12); k++) {                        // arcs crawling from the core to the shell
            float a = h(k, 971) * TAU + (float) c.t * (0.6f + h(k, 973)), b = (h(k, 975) - 0.5f) * 2.4f;
            bolt(e, 0, 0, 0, cos(a) * cos(b) * r * 1.7f, sin(b) * r * 1.7f, sin(a) * cos(b) * r * 1.7f, 5, r * 0.5f, r * 0.05f, al(k % 2 == 0 ? c.l2 : 0xFFFFFFFF, 0.8f * c.vis), 980 + k + (int) (c.t * 6), c.t);
        }
        e.pop();
    });

    static final SkyScene3D KALEIDO = scene("kaleido", (e, c) -> {
        base(e, c, 0.30f, c.n(40, 80, 140), 0.003f, 18);
        float[] d = new float[3];
        dir(60f, 40f, d);
        float dist = c.R * 0.7f;
        if (!c.visible(d[0], d[1], d[2], 0.9f)) return;
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
        int layers = c.n(2, 3, 4), wedges = c.n(6, 8, 12);
        for (int l = 0; l < layers; l++) {
            e.push().rotY((float) (c.t * (12 + 9 * l) * (l % 2 == 0 ? 1 : -1))).rotX((float) (30 + c.t * 8 * (l + 1))).rotZ(l * 25f);
            float r0 = c.R * (0.04f + 0.035f * l), r1 = r0 * 1.9f;
            for (int w = 0; w < wedges; w++) {
                float a0 = TAU * w / wedges, a1 = TAU * (w + 1) / wedges, am = (a0 + a1) / 2;
                int col = al(mix(c.l1, c.l2, (float) (0.5 + 0.5 * Math.sin(w * 0.9 + l + c.t * 0.5))), (0.55f - 0.08f * l) * c.vis);
                // mirrored triangles: alternate wedges flip inward/outward
                boolean flip = w % 2 == 0;
                e.quad(r0 * cos(a0), 0, r0 * sin(a0), r0 * cos(a1), 0, r0 * sin(a1), (flip ? r1 : r0 * 0.4f) * cos(am), flip ? r0 * 0.9f : -r0 * 0.9f, (flip ? r1 : r0 * 0.4f) * sin(am),
                       (flip ? r1 : r0 * 0.4f) * cos(am), flip ? r0 * 0.9f : -r0 * 0.9f, (flip ? r1 : r0 * 0.4f) * sin(am), col, true);
            }
            e.pop();
        }
        e.sphere(c.R * 0.015f, 3, 6, al(0xFFFFFFFF, 0.9f * c.vis), true);
        e.pop();
    });

    static final SkyScene3D WATERCOLOR = scene("watercolor", (e, c) -> {
        base(e, c, 0.45f, c.n(0, 20, 40), 0.003f, 19);
        float[] d = new float[3];
        int n = c.n(8, 14, 22);
        for (int i = 0; i < n; i++) {                                       // overlapping translucent blots at different depths
            float az = 360f * h(i, 981) + (float) c.t * (0.3f + 0.4f * h(i, 983)), el = 8f + 60f * h(i, 985);
            dir(az, el, d);
            if (!c.visible(d[0], d[1], d[2], 0.4f)) continue;
            float dist = c.R * (0.35f + 0.6f * h(i, 987));
            face(e, d[0], d[1], d[2], dist);
            int col = mix(c.l1, c.l2, h(i, 989));
            float s = c.R * (0.08f + 0.12f * h(i, 991));
            disc(e, s, c.n(8, 12, 16), al(col, (0.13f + 0.12f * h(i, 993)) * c.vis), true);
            e.translate(s * 0.25f, s * 0.15f, 0.02f * dist);
            disc(e, s * 0.65f, c.n(8, 12, 16), al(mix(col, 0xFFFFFFFF, 0.3f), 0.12f * c.vis), true);
            e.pop();
        }
        weather(e, c);
    });

    static final SkyScene3D BIOLUME = scene("biolume", (e, c) -> {
        base(e, c, 0.45f, c.n(0, 25, 50), 0.003f, 20);
        int n = c.n(20, 40, 70);
        for (int i = 0; i < n; i++) {
            float a = h(i, 1001) * TAU, r = 4f + c.R * 0.9f * (float) Math.pow(h(i, 1003), 1.5);
            float rise = (float) ((c.t * (0.03 + 0.04 * h(i, 1005)) + h(i, 1007)) % 1.0);
            float y = -6f + rise * c.R * 0.9f, x = r * cos(a) + 2f * sin(c.t * 0.4 + i), z = r * sin(a);
            float s = (0.06f + 0.22f * h(i, 1009)) * (1f + r * 0.02f);
            float glow = (0.5f + 0.5f * sin(c.t * 1.1 + i * 1.9)) * c.vis;
            int col = mix(c.l1, c.l2, h(i, 1011));
            e.push().translate(x, y, z);
            e.sphere(s, 3, c.n(5, 6, 8), al(col, 0.9f * glow), true);
            e.sphere(s * 2.2f, 3, c.n(5, 6, 8), al(col, 0.16f * glow), true);
            e.pop();
        }
    });

    static final SkyScene3D LIGHT_PILLARS = scene("light_pillars", (e, c) -> {
        base(e, c, 0.30f, c.n(80, 150, 240), 0.003f, 21);
        float[] d = new float[3];
        int n = c.n(7, 11, 16);
        for (int i = 0; i < n; i++) {
            dir(360f * h(i, 1021), 0, d);
            float dist = c.R * (0.5f + 0.45f * h(i, 1023));
            if (!c.visible(d[0], 0.3f, d[2], 0.2f)) continue;
            float hh = c.R * (0.25f + 0.25f * h(i, 1025)) * (1f + 0.25f * c.beat + 0.1f * sin(c.t * 1.2 + i));
            float w = c.R * (0.006f + 0.008f * h(i, 1027));
            int col = mix(c.l1, c.l2, h(i, 1029));
            for (int k = 0; k < 3; k++) {                                   // stacked boxes: bright base fading upward
                float f = k / 3f;
                e.box(d[0] * dist, hh * (f + 0.17f), d[2] * dist, w * (1.5f - f), hh / 3f * 1.02f, w * (1.5f - f), al(col, (0.8f - 0.55f * f) * c.vis), true);
            }
            face(e, d[0], 0.0f, d[2], dist);
            halo(e, w * 5f, col, 0.35f * c.vis, 2, 10);
            e.pop();
        }
    });

    private static final class Shell { float x, y, z; }

    static final SkyScene3D FIREWORKS = scene("fireworks", (e, c) -> {
        base(e, c, 0.30f, c.n(80, 140, 220), 0.003f, 22);
        float[] d = new float[3];
        int bursts = c.n(3, 4, 6), sparks = c.n(14, 24, 36);
        for (int b = 0; b < bursts; b++) {
            double per = 2.6 + 1.5 * h(b, 1041), ph = c.t / per + h(b, 1043);
            int cycle = (int) ph;
            float f = (float) (ph - cycle) * (float) per;                  // seconds since this burst started
            float life = 2.0f;
            if (f > life) continue;
            dir(360f * h(b + cycle * 5, 1045), 28f + 35f * h(b + cycle * 7, 1047), d);
            float dist = c.R * (0.45f + 0.4f * h(b + cycle * 3, 1049));
            if (!c.visible(d[0], d[1], d[2], 0.5f)) continue;
            int col = RAINBOW[(b + cycle) % 7];
            float rr = c.R * 0.16f * (1f - (float) Math.exp(-f * 3.2f)), fall = c.R * 0.02f * f * f;
            float fade = Math.max(0f, 1f - f / life);
            e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
            if (f < 0.3f) e.sphere(c.R * 0.02f, 3, 6, al(0xFFFFFFFF, (1 - f / 0.3f) * c.vis), true);   // flash
            for (int i = 0; i < sparks; i++) {
                float u = h(i, 1051 + b) * 2 - 1, a = h(i, 1053 + b) * TAU, r = (float) Math.sqrt(1 - u * u);
                e.cube(r * cos(a) * rr, u * rr - fall, r * sin(a) * rr, c.R * 0.007f, al(mix(col, 0xFFFFFFFF, 0.3f * h(i, 1055)), fade * c.vis), true);
            }
            e.pop();
        }
    });
}
