package com.tuneflow.core.sky3d;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.render3d.Emitter;

/**
 * Procedural sky objects shared by the scenes: star shells, glowing discs / halos / rings, lit spheres, curtains,
 * clouds, streaks, bursts, weather volumes. All of them are real quads placed in 3D (different distances, facing
 * the viewer only where a sprite is the right thing, e.g. a star), never a screen-space image.
 */
public final class SkyKit {
    private SkyKit() {}

    public static final float TAU = 6.2831853f;

    public static float h(int i, int salt) {
        int x = i * 374761393 + salt * 668265263;
        x = (x ^ (x >>> 13)) * 1274126177;
        x ^= x >>> 16;
        return (x & 0xFFFFFF) / 16777215f;
    }

    public static int al(int argb, float a) { return Argb.withAlpha(argb, Math.round(255f * Math.max(0f, Math.min(1f, a)))); }
    public static int mix(int a, int b, float t) { return Argb.lerp(a, b, Math.max(0f, Math.min(1f, t))); }
    public static float sin(double x) { return (float) Math.sin(x); }
    public static float cos(double x) { return (float) Math.cos(x); }

    /** Unit direction from azimuth / elevation in degrees (azimuth 0 = +Z, increasing towards -X like SkyHole3D used). */
    public static void dir(float azDeg, float elDeg, float[] out) {
        double az = Math.toRadians(azDeg), el = Math.toRadians(elDeg);
        out[0] = (float) (-Math.sin(az) * Math.cos(el)); out[1] = (float) Math.sin(el); out[2] = (float) (Math.cos(az) * Math.cos(el));
    }

    /** Moves the origin to dist*d and turns local +Z towards the viewer (the anchor). Caller must pop(). */
    public static Emitter face(Emitter e, float dx, float dy, float dz, float dist) {
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, -dz)), pitch = (float) Math.toDegrees(Math.asin(Math.max(-1f, Math.min(1f, dy))));
        return e.push().translate(dx * dist, dy * dist, dz * dist).rotY(yaw).rotX(pitch);
    }

    // ------------------------------------------------------------------ flat shapes in the local XY plane (+Z towards viewer)

    /** Filled disc made of a fan of quads. */
    public static void disc(Emitter e, float r, int seg, int argb, boolean glow) {
        for (int i = 0; i < seg; i++) {
            float a0 = TAU * i / seg, a1 = TAU * (i + 1) / seg;
            e.quad(0, 0, 0, r * cos(a0), r * sin(a0), 0, r * cos(a1), r * sin(a1), 0, 0, 0, 0, argb, glow);
        }
    }

    public static void ring(Emitter e, float r0, float r1, int seg, int argb, boolean glow) {
        for (int i = 0; i < seg; i++) {
            float a0 = TAU * i / seg, a1 = TAU * (i + 1) / seg;
            e.quad(r0 * cos(a0), r0 * sin(a0), 0, r1 * cos(a0), r1 * sin(a0), 0, r1 * cos(a1), r1 * sin(a1), 0, r0 * cos(a1), r0 * sin(a1), 0, argb, glow);
        }
    }

    /** Soft glow: concentric translucent discs, brightest in the middle (local, facing +Z). */
    public static void halo(Emitter e, float r, int argb, float alpha, int layers, int seg) {
        for (int k = layers; k >= 1; k--) {
            float f = (float) k / layers;
            disc(e, r * f, seg, al(argb, alpha * (1.05f - f) * 0.9f / (1f + layers * 0.15f)), true);
        }
    }

    // ------------------------------------------------------------------ stars

    /**
     * A shell of stars at DIFFERENT distances (0.6R..1.0R): each star is a camera-facing sprite, so their relative
     * motion when the anchor shifts is true parallax. {@code salt} lets scenes have different fields.
     */
    public static void stars(Emitter e, SkyCtx c, int count, float size, float alpha, int salt) {
        float[] d = new float[3];
        for (int i = 0; i < count; i++) {
            float u = h(i, 101 + salt) * 2f - 1f, a = h(i, 103 + salt) * TAU, r = (float) Math.sqrt(1 - u * u);
            d[0] = r * cos(a); d[1] = u; d[2] = r * sin(a);
            if (d[1] < -0.15f || !c.visible(d[0], d[1], d[2], 0.02f)) continue;
            float depth = 0.6f + 0.4f * h(i, 105 + salt);
            float mag = 0.35f + 0.65f * h(i, 109 + salt);
            float tw = 0.6f + 0.4f * sin(c.t * (0.8 + 2.2 * h(i, 107 + salt)) + i);
            float temp = h(i, 113 + salt);
            int col = temp < 0.2f ? 0xFFAFC8FF : temp > 0.8f ? 0xFFFFD6A8 : 0xFFFFFFFF;
            face(e, d[0], d[1], d[2], c.R * depth);
            e.sq(0, 0, 0, size * c.R * (0.5f + mag), al(col, mag * tw * alpha), true);
            e.pop();
        }
    }

    // ------------------------------------------------------------------ bodies

    /** A lit sphere: dark side + lit side offset towards the light direction, plus a glow halo. */
    public static void body(Emitter e, SkyCtx c, float dx, float dy, float dz, float dist, float rad, int col, int lit, float haloAlpha) {
        if (!c.visible(dx, dy, dz, rad / dist + 0.05f)) return;
        e.push().translate(dx * dist, dy * dist, dz * dist);
        int seg = c.n(8, 12, 18), lat = c.n(5, 7, 10);
        e.sphere(rad, lat, seg, col, false);
        e.push().translate(-dx * rad * 0.04f, 0.0f, -dz * rad * 0.04f).sphere(rad * 1.012f, lat, seg, al(lit, 0.55f), true).pop();
        e.pop();
        if (haloAlpha > 0) {
            face(e, dx, dy, dz, dist * 0.99f);
            halo(e, rad * 2.8f, lit, haloAlpha, c.n(3, 4, 6), c.n(12, 18, 28));
            e.pop();
        }
    }

    /** Sphere whose latitude bands have different colours (gas giants). */
    public static void bandedSphere(Emitter e, float r, int bands, int lon, int[] colors, double rot, boolean glow) {
        for (int i = 0; i < bands; i++) {
            double t0 = Math.PI * i / bands - Math.PI / 2, t1 = Math.PI * (i + 1) / bands - Math.PI / 2;
            int col = colors[(i * 7 + (i >> 1)) % colors.length];
            for (int j = 0; j < lon; j++) {
                double p0 = rot + TAU * j / lon, p1 = rot + TAU * (j + 1) / lon;
                int cc = Argb.mulRgb(col, 0.82f + 0.18f * sin(p0 * 2 + i));
                e.quad((float) (r * Math.cos(t0) * Math.cos(p1)), (float) (r * Math.sin(t0)), (float) (r * Math.cos(t0) * Math.sin(p1)),
                    (float) (r * Math.cos(t0) * Math.cos(p0)), (float) (r * Math.sin(t0)), (float) (r * Math.cos(t0) * Math.sin(p0)),
                    (float) (r * Math.cos(t1) * Math.cos(p0)), (float) (r * Math.sin(t1)), (float) (r * Math.cos(t1) * Math.sin(p0)),
                    (float) (r * Math.cos(t1) * Math.cos(p1)), (float) (r * Math.sin(t1)), (float) (r * Math.cos(t1) * Math.sin(p1)), cc, glow);
            }
        }
    }

    // ------------------------------------------------------------------ structures

    /**
     * A vertical curtain (aurora, light sheet): {@code segs} strips along an arc at distance {@code dist}, each strip
     * split into {@code bands} stacked quads that fade upward; the arc waves in depth and height.
     */
    public static void curtain(Emitter e, SkyCtx c, float az0, float az1, float baseEl, float heightDeg, float dist,
                               int segs, int bands, int colA, int colB, float alpha, double t, float wave, int salt) {
        float[] d0 = new float[3], d1 = new float[3];
        for (int s = 0; s < segs; s++) {
            float f0 = (float) s / segs, f1 = (float) (s + 1) / segs;
            float w0 = wave * sin(t * 0.5 + f0 * 7f + salt), w1 = wave * sin(t * 0.5 + f1 * 7f + salt);
            float az_0 = az0 + (az1 - az0) * f0, az_1 = az0 + (az1 - az0) * f1;
            dir(az_0, 0, d0); dir(az_1, 0, d1);
            if (!c.visible(d0[0], 0.3f, d0[2], 0.5f)) continue;
            float ds0 = dist * (1f + 0.07f * w0), ds1 = dist * (1f + 0.07f * w1);
            float flick = 0.55f + 0.45f * sin(t * 1.3 + f0 * 11f + salt * 3f);
            for (int b = 0; b < bands; b++) {
                float g0 = (float) b / bands, g1 = (float) (b + 1) / bands;
                float e0 = baseEl + heightDeg * g0 * (1f + 0.25f * w0), e1 = baseEl + heightDeg * g1 * (1f + 0.25f * w1);
                float y0 = (float) Math.tan(Math.toRadians(e0)) , y1 = (float) Math.tan(Math.toRadians(e1));
                float cl0 = (float) Math.cos(Math.toRadians(e0)), cl1 = (float) Math.cos(Math.toRadians(e1));
                float aa = alpha * flick * (1f - g0 * 0.85f) * (b == 0 ? 0.6f : 1f);
                int col = al(mix(colA, colB, g0 + 0.3f * sin(t * 0.3 + f0 * 5f)), aa);
                e.quad(d0[0] * ds0 * cl0 / 1f, ds0 * sin(Math.toRadians(e0)), d0[2] * ds0 * cl0,
                       d1[0] * ds1 * cl0, ds1 * sin(Math.toRadians(e0)), d1[2] * ds1 * cl0,
                       d1[0] * ds1 * cl1, ds1 * sin(Math.toRadians(e1)), d1[2] * ds1 * cl1,
                       d0[0] * ds0 * cl1, ds0 * sin(Math.toRadians(e1)), d0[2] * ds0 * cl1, col, true);
            }
        }
    }

    /** A volumetric cloud: a cluster of flattened low-poly spheres (real 3D, lit from above). */
    public static void cloud(Emitter e, SkyCtx c, float dx, float dy, float dz, float dist, float size, int col, int shade, int puffs, int salt) {
        if (!c.visible(dx, dy, dz, size / dist + 0.1f)) return;
        e.push().translate(dx * dist, dy * dist, dz * dist);
        for (int i = 0; i < puffs; i++) {
            float ox = (h(i, 201 + salt) - 0.5f) * size * 1.6f, oy = (h(i, 203 + salt) - 0.4f) * size * 0.35f, oz = (h(i, 205 + salt) - 0.5f) * size * 0.9f;
            float r = size * (0.28f + 0.3f * h(i, 207 + salt));
            e.push().translate(ox, oy, oz).scale(1f, 0.55f, 1f);
            e.sphere(r, c.n(3, 3, 4), c.n(5, 6, 7), shade, false);
            if (c.quality >= 1) e.push().translate(0, r * 0.18f, 0).sphere(r * 0.86f, c.n(3, 3, 4), c.n(5, 6, 7), col, false).pop();
            e.pop();
        }
        e.pop();
    }

    /** A streak (meteor / rain / warp star): thick line from p to p+v with a fading tail of 3 segments. */
    public static void streak(Emitter e, float x, float y, float z, float vx, float vy, float vz, float th, int argb) {
        for (int k = 0; k < 3; k++) {
            float f0 = k / 3f, f1 = (k + 1) / 3f;
            e.line(x - vx * f0, y - vy * f0, z - vz * f0, x - vx * f1, y - vy * f1, z - vz * f1, th * (1f - 0.25f * k), al(argb, ((argb >>> 24) / 255f) * (1f - 0.3f * k)), true);
        }
    }

    // ------------------------------------------------------------------ near particles (weather, fireflies)

    /**
     * Weather as real particles in a box around the CAMERA (2..14 blocks): rain streaks, snow flakes, embers, petals.
     * Positions wrap with time so they never run out; depth gives genuine parallax while walking.
     */
    public static void weather(Emitter e, SkyCtx c) {
        if (c.weather == null || c.weather.equals("NONE") || c.weatherAmount <= 0.02f) return;
        int n = Math.round(c.n(26, 60, 110) * Math.min(1f, c.weatherAmount * 1.3f));
        final float W = 22f, H = 16f;
        for (int i = 0; i < n; i++) {
            float bx = (h(i, 301) - 0.5f) * W, bz = (h(i, 303) - 0.5f) * W, ph = h(i, 305), spd = 0.7f + 0.6f * h(i, 307);
            float x, y, z;
            switch (c.weather) {
                case "RAIN" -> {
                    float fall = (float) ((c.t * 14f * spd + ph * H) % H);
                    x = bx + fall * 0.12f; y = H / 2 - fall; z = bz;
                    e.line(c.camX + x, c.camY + y, c.camZ + z, c.camX + x + 0.04f, c.camY + y + 0.9f, c.camZ + z, 0.018f, al(0xFFB4CCEE, 0.55f * c.vis), true);
                    continue;
                }
                case "SNOW" -> {
                    float fall = (float) ((c.t * 1.6f * spd + ph * H) % H);
                    x = bx + 0.6f * sin(c.t * 0.7 + i); y = H / 2 - fall; z = bz + 0.6f * cos(c.t * 0.6 + i * 1.3);
                    e.push().translate(c.camX + x, c.camY + y, c.camZ + z).rotY((float) (c.t * 40 + i * 30)).rotX(20f);
                    e.sq(0, 0, 0, 0.05f + 0.04f * h(i, 309), al(0xFFFFFFFF, 0.8f), true);
                    e.pop();
                    continue;
                }
                case "EMBERS" -> {
                    float rise = (float) ((c.t * 1.8f * spd + ph * H) % H);
                    x = bx + 0.8f * sin(c.t + i); y = -H / 2 + rise; z = bz;
                    float f = 1f - rise / H;
                    e.push().translate(c.camX + x, c.camY + y, c.camZ + z).rotY((float) (c.t * 90)).rotX(30f);
                    e.sq(0, 0, 0, 0.045f, al(mix(0xFFFF5A1A, 0xFFFFC040, f), (0.3f + 0.7f * f) * c.vis), true);
                    e.pop();
                    continue;
                }
                default -> { // PETALS
                    float fall = (float) ((c.t * 1.1f * spd + ph * H) % H);
                    x = bx + 1.4f * sin(c.t * 0.5 + i); y = H / 2 - fall; z = bz + 1.0f * cos(c.t * 0.4 + i * 0.7);
                    e.push().translate(c.camX + x, c.camY + y, c.camZ + z).rotY((float) (c.t * 70 + i * 50)).rotX((float) (c.t * 50 + i * 20));
                    e.quad(-0.07f, 0, 0, 0, -0.04f, 0, 0.07f, 0, 0, 0, 0.05f, 0, al(mix(0xFFFFB7D0, 0xFFFFE0EC, h(i, 311)), 0.85f * c.vis), false);
                    e.pop();
                    continue;
                }
            }
        }
    }

    /** Background dome: banded hemisphere shell (top colour up, horizon colour low), translucent so the vanilla sky shows through. */
    public static void dome(Emitter e, SkyCtx c, float alpha) {
        int rings = c.n(3, 5, 7), segs = c.n(10, 14, 20);
        float R = c.R * 1.05f;
        float minEl = 7f, maxEl = 88f;
        for (int r = 0; r < rings; r++) {
            float g0 = (float) r / rings, g1 = (float) (r + 1) / rings;
            double e0 = Math.toRadians(minEl + (maxEl - minEl) * g0), e1 = Math.toRadians(minEl + (maxEl - minEl) * g1);
            int col = al(mix(c.horizon, c.top, g0 * 0.9f + 0.1f), alpha * (0.25f + 0.75f * (1f - g0 * 0.5f)) * (g0 < 0.1f ? 0.5f : 1f));
            for (int s = 0; s < segs; s++) {
                double a0 = TAU * s / segs, a1 = TAU * (s + 1) / segs;
                if (!c.visible((float) Math.cos(a0), 0.4f, (float) Math.sin(a0), 0.8f)) continue;
                float c0 = (float) Math.cos(e0), c1 = (float) Math.cos(e1), s0 = (float) Math.sin(e0), s1 = (float) Math.sin(e1);
                e.quad(R * c0 * cos(a0), R * s0, R * c0 * sin(a0), R * c0 * cos(a1), R * s0, R * c0 * sin(a1),
                       R * c1 * cos(a1), R * s1, R * c1 * sin(a1), R * c1 * cos(a0), R * s1, R * c1 * sin(a0), col, true);
            }
        }
    }
}
