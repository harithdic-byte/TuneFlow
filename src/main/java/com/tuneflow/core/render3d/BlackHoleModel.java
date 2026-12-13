package com.tuneflow.core.render3d;

import com.tuneflow.core.color.Argb;

/**
 * 3D black hole built from real geometry. Original design (the composition - dark horizon, hot rim, a flat tilted
 * accretion disk with Doppler-bright side, gravitationally lensed halo - follows the LyricsFlow black-hole sky as a
 * visual reference, but all geometry and maths here are new).
 *
 * Frame: origin = the hole, +Z = towards the viewer, +Y = up. The horizon (shadow) has radius 1; the caller scales it.
 * Painter's order (back to front) is part of the contract: far half of the disk, jets, horizon sphere, lensed halo,
 * photon ring, near half of the disk, particles. Everything goes to the glow (emissive) layer so the order is exact.
 */
public final class BlackHoleModel {
    private BlackHoleModel() {}

    public static final float DISK_IN = 1.55f, DISK_OUT = 6.6f, TILT_DEG = 15f;

    /** quality 0 = low, 1 = reduced, 2 = full. */
    public static void build(Emitter e, double t, int quality, float vis, int c1, int c2) {
        if (vis <= 0.01f) return;
        int nA = quality >= 2 ? 112 : quality == 1 ? 64 : 36;
        int nR = quality >= 2 ? 18 : quality == 1 ? 10 : 5;
        int nP = quality >= 2 ? 150 : quality == 1 ? 70 : 24;
        float prevA = e.alpha();
        e.alpha(prevA * vis);

        outerGlow(e, quality, c1);
        // ---- back: far half of disk, jets
        e.push().rotX(TILT_DEG);
        disk(e, t, nA, nR, c1, c2, true);
        e.pop();
        jets(e, t, quality, c1);
        particles(e, t, nP, c1, true);
        // ---- the horizon
        e.sphere(1.0f, quality >= 2 ? 12 : 8, quality >= 2 ? 20 : 12, 0xFF000000, true);
        // ---- lensed images of the far side of the disk bend over and under the horizon (always facing the viewer)
        lensedHalo(e, t, nA, c1, c2);
        photonRing(e, t, nA, c1);
        // ---- near half of the disk crosses in front
        e.push().rotX(TILT_DEG);
        disk(e, t, nA, nR, c1, c2, false);
        e.pop();
        particles(e, t, nP, c1, false);
        e.alpha(prevA);
    }

    // ------------------------------------------------------------------ noise
    static float hash(int x, int y) {
        int h = x * 374761393 + y * 668265263;
        h = (h ^ (h >>> 13)) * 1274126177;
        h ^= h >>> 16;
        return (h & 0xFFFFFF) / 16777215f;
    }

    static float vnoise(float x, float y) {
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y);
        float fx = x - ix, fy = y - iy;
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy);
        float a = hash(ix, iy), b = hash(ix + 1, iy), c = hash(ix, iy + 1), d = hash(ix + 1, iy + 1);
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy;
    }

    static float clamp01(float v) { return v < 0 ? 0 : Math.min(1, v); }
    static float smooth(float a, float b, float v) { float t = clamp01((v - a) / (b - a)); return t * t * (3 - 2 * t); }

    /** Black-body-ish ramp: white-gold in the centre, preset orange, then the preset's deep colour. */
    static int ramp(float u, int c1, int c2) {
        int hot = 0xFFFFF2D8;
        int mid = Argb.opaque(c1), cold = Argb.opaque(c2);
        if (u < 0.3f) return Argb.lerp(hot, mid, smooth(0f, 0.3f, u));
        return Argb.lerp(mid, cold, smooth(0.3f, 1f, u));
    }

    // ------------------------------------------------------------------ accretion disk
    private static void disk(Emitter e, double t, int nA, int nR, int c1, int c2, boolean backHalf) {
        double ts = Math.toRadians(TILT_DEG), cs = Math.cos(ts);
        for (int j = 0; j < nR; j++) {
            float u0 = j / (float) nR, u1 = (j + 1) / (float) nR;
            float r0 = DISK_IN + (DISK_OUT - DISK_IN) * (float) Math.pow(u0, 1.6), r1 = DISK_IN + (DISK_OUT - DISK_IN) * (float) Math.pow(u1, 1.6);
            float um = (u0 + u1) * 0.5f;
            float rm = (r0 + r1) * 0.5f;
            double omega = 1.2 / Math.pow(rm, 1.5) * 4.0;            // differential rotation: inner parts orbit faster
            for (int i = 0; i < nA; i++) {
                double a0 = 2 * Math.PI * i / nA, a1 = 2 * Math.PI * (i + 1) / nA, am = (a0 + a1) / 2;
                boolean back = Math.sin(am) < 0;
                if (back != backHalf) continue;
                float ph = (float) (am - t * omega);
                float streak = 0.55f + 0.45f * vnoise(ph * 3.0f + 11f, rm * 1.7f) ;
                float fine = 0.75f + 0.25f * vnoise(ph * 9.0f, rm * 5f + 3f);
                float heat = 1f - um;
                // Doppler beaming: the side moving towards us is brighter and whiter, the receding side dimmer and redder
                float vz = (float) (Math.cos(am) * cs);
                float beam = 1f + 0.85f * vz;
                float inten = clamp01((0.35f + 0.85f * heat) * streak * fine * Math.max(0.15f, beam));
                int col = ramp(clamp01(um * 1.05f - 0.12f * vz), c1, c2);
                if (vz > 0.3f) col = Argb.lerp(col, 0xFFFFFFFF, 0.25f * (vz - 0.3f) * heat);
                int alpha = Math.round(255 * clamp01(inten * (um < 0.04f ? 0.8f : 1f) * (1f - smooth(0.62f, 1f, um))));
                if (alpha < 6) continue;
                col = Argb.mulRgb(col, 0.55f + 0.7f * inten);
                float ca0 = (float) Math.cos(a0), sa0 = (float) Math.sin(a0), ca1 = (float) Math.cos(a1), sa1 = (float) Math.sin(a1);
                e.quad(r0 * ca0, 0, r0 * sa0, r1 * ca0, 0, r1 * sa0, r1 * ca1, 0, r1 * sa1, r0 * ca1, 0, r0 * sa1, Argb.withAlpha(col, alpha), true);
            }
        }
    }

    // ------------------------------------------------------------------ lensing
    private static void lensedHalo(Emitter e, double t, int nA, int c1, int c2) {
        int n = Math.max(32, nA);
        int rings = 6;
        for (int j = 0; j < rings; j++) {
            float r0 = 1.03f + 1.25f * (float) Math.pow(j / (float) rings, 1.5f), r1 = 1.03f + 1.25f * (float) Math.pow((j + 1) / (float) rings, 1.5f);
            float fall = (float) Math.exp(-(r0 - 1.03f) / 0.42f);
            for (int i = 0; i < n; i++) {
                double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n, am = (a0 + a1) / 2;
                // strongest above and below the horizon (that is where the far side of the disk is bent into view)
                float pole = 0.3f + 0.7f * (float) Math.pow(Math.abs(Math.sin(am)), 1.4);
                float flow = 0.7f + 0.3f * vnoise((float) (am * 3.0 - t * 0.7) + 5f, j * 0.8f);
                float doppler = 1f + 0.5f * (float) Math.cos(am);
                float inten = clamp01(fall * pole * flow * doppler * 1.1f);
                int alpha = Math.round(255 * inten);
                if (alpha < 6) continue;
                int col = ramp(clamp01(0.08f + j * 0.12f), c1, c2);
                float ca0 = (float) Math.cos(a0), sa0 = (float) Math.sin(a0), ca1 = (float) Math.cos(a1), sa1 = (float) Math.sin(a1);
                e.quad(r0 * ca0, r0 * sa0, 0.02f, r1 * ca0, r1 * sa0, 0.02f, r1 * ca1, r1 * sa1, 0.02f, r0 * ca1, r0 * sa1, 0.02f, Argb.withAlpha(col, alpha), true);
            }
        }
    }

    private static void photonRing(Emitter e, double t, int nA, int c1) {
        int n = Math.max(48, nA);
        float pulse = 0.85f + 0.15f * (float) Math.sin(t * 1.7);
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            float ca0 = (float) Math.cos(a0), sa0 = (float) Math.sin(a0), ca1 = (float) Math.cos(a1), sa1 = (float) Math.sin(a1);
            float r0 = 1.005f, r1 = 1.07f;
            int core = Argb.withAlpha(Argb.lerp(0xFFFFF4DC, Argb.opaque(c1), 0.25f), Math.round(235 * pulse));
            e.quad(r0 * ca0, r0 * sa0, 0.03f, r1 * ca0, r1 * sa0, 0.03f, r1 * ca1, r1 * sa1, 0.03f, r0 * ca1, r0 * sa1, 0.03f, core, true);
        }
    }

    private static void outerGlow(Emitter e, int quality, int c1) {
        int rings = quality >= 2 ? 8 : 5, n = quality >= 2 ? 48 : 28;
        for (int j = 0; j < rings; j++) {
            float r0 = 1.2f + j * 1.1f, r1 = r0 + 1.1f;
            int alpha = Math.round(46f * (float) Math.exp(-j * 0.45));
            int col = Argb.withAlpha(Argb.lerp(Argb.opaque(c1), 0xFF301008, 0.5f + 0.06f * j), alpha);
            for (int i = 0; i < n; i++) {
                double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
                float ca0 = (float) Math.cos(a0), sa0 = (float) Math.sin(a0), ca1 = (float) Math.cos(a1), sa1 = (float) Math.sin(a1);
                e.quad(r0 * ca0, r0 * sa0, -1.5f, r1 * ca0, r1 * sa0, -1.5f, r1 * ca1, r1 * sa1, -1.5f, r0 * ca1, r0 * sa1, -1.5f, col, true);
            }
        }
    }

    // ------------------------------------------------------------------ jets
    private static void jets(Emitter e, double t, int quality, int c1) {
        int seg = quality >= 2 ? 16 : 8;
        int col = Argb.lerp(0xFFBFD8FF, Argb.opaque(c1), 0.2f);
        for (int sd = -1; sd <= 1; sd += 2) {
            float px = 0, py = sd * 0.95f;
            float pw = 0.07f;
            for (int k = 1; k <= seg; k++) {
                float u = k / (float) seg;
                float y = sd * (0.95f + 9f * u);
                float x = (float) Math.sin(t * 1.6 - u * 5.0) * 0.10f * u;
                float w = 0.07f + 0.55f * u * u;
                int a = Math.round(95 * (1 - u) * (0.65f + 0.35f * (float) Math.sin(t * 3.0 - u * 9.0)));
                if (a > 3) {
                    // soft camera-facing ribbon: bright core strip + wide faint strip
                    e.quad(px - pw, py, -0.4f, x - w, y, -0.4f, x + w, y, -0.4f, px + pw, py, -0.4f, Argb.withAlpha(col, a / 3), true);
                    e.quad(px - pw * 0.35f, py, -0.39f, x - w * 0.35f, y, -0.39f, x + w * 0.35f, y, -0.39f, px + pw * 0.35f, py, -0.39f, Argb.withAlpha(0xFFFFFFFF, a), true);
                }
                px = x; py = y; pw = w;
            }
        }
    }

    // ------------------------------------------------------------------ infalling matter
    private static void particles(Emitter e, double t, int n, int c1, boolean backHalf) {
        double ts = Math.toRadians(TILT_DEG), cs = Math.cos(ts), sn = Math.sin(ts);
        for (int i = 0; i < n; i++) {
            float life = (float) ((t * (0.045 + 0.05 * hash(i, 3)) + hash(i, 7)) % 1.0);
            float r = DISK_OUT * 0.95f - (DISK_OUT * 0.95f - DISK_IN * 0.8f) * life * life;
            double ang = hash(i, 11) * 6.2832 + t * 4.8 / Math.pow(r, 1.5) * 1.0;
            if ((Math.sin(ang) < 0) != backHalf) continue;
            float x = (float) Math.cos(ang) * r, z0 = (float) Math.sin(ang) * r, y0 = (hash(i, 19) - 0.5f) * 0.16f * r;
            // apply the disk tilt about X by hand (these are billboards, so they are not under the emitter's tilt)
            float y = (float) (y0 * cs - z0 * sn), z = (float) (y0 * sn + z0 * cs);
            float size = 0.018f + 0.03f * hash(i, 23);
            int a = Math.round(220 * (float) Math.sin(Math.PI * life));
            if (a < 8) continue;
            e.sq(x, y, z, size, Argb.withAlpha(Argb.lerp(0xFFFFE8C0, Argb.opaque(c1), life), a), true);
        }
    }
}
