package com.tuneflow.core.sky3d;

import com.tuneflow.core.render3d.Emitter;

import java.util.function.BiConsumer;

import static com.tuneflow.core.sky3d.SkyKit.*;

/** Small building blocks used by several scene files. */
final class SceneUtil {
    private SceneUtil() {}

    static SkyScene3D scene(String id, BiConsumer<Emitter, SkyCtx> body) {
        return new SkyScene3D() {
            @Override public String id() { return id; }
            @Override public void build(Emitter e, SkyCtx c) { body.accept(e, c); }
        };
    }

    /** Dome + stars: the base layers almost every scene starts with. */
    static void base(Emitter e, SkyCtx c, float domeAlpha, int stars, float starSize, int salt) {
        dome(e, c, domeAlpha * c.vis);
        if (c.starAmount > 0.02f && stars > 0) stars(e, c, Math.round(stars * Math.min(1f, 0.3f + c.starAmount)), starSize, c.starAmount, salt);
    }

    /** A volumetric nebula blob: translucent glow discs stacked at slightly different depths, facing the viewer. */
    static void nebula(Emitter e, SkyCtx c, float az, float el, float dist, float size, int col, float alpha, int puffs, int salt) {
        float[] d = new float[3];
        dir(az, el, d);
        if (!c.visible(d[0], d[1], d[2], size / dist + 0.1f)) return;
        for (int i = 0; i < puffs; i++) {
            float ox = (h(i, 401 + salt) - 0.5f) * size, oy = (h(i, 403 + salt) - 0.5f) * size * 0.7f;
            float dd = dist * (0.96f + 0.08f * h(i, 405 + salt));
            face(e, d[0], d[1], d[2], dd);
            e.translate(ox, oy, 0);
            disc(e, size * (0.25f + 0.35f * h(i, 407 + salt)), c.n(8, 12, 16), al(mix(col, 0xFFFFFFFF, 0.15f * h(i, 409 + salt)), alpha * (0.5f + 0.5f * h(i, 411 + salt))), true);
            e.pop();
        }
    }

    /** Shooting stars (3D streaks that fly across at different distances). */
    static void meteors(Emitter e, SkyCtx c, int n, float speed, int col, float radiantAz, float radiantEl) {
        float[] r = new float[3];
        dir(radiantAz, radiantEl, r);
        for (int i = 0; i < n; i++) {
            float period = 3.2f + 2.5f * h(i, 501);
            double ph = (c.t / period + h(i, 503)) % 1.0;
            float life = (float) ph / 0.28f;                  // each meteor lives 28% of its period
            if (life >= 1f) continue;
            float u = h(i + (int) (c.t / period + h(i, 503)) * 7, 505) * 2f - 1f, a = h(i + (int) (c.t / period + h(i, 503)) * 7, 507) * TAU;
            float az = radiantAz + 60f * (h(i + (int) (c.t / period) * 3, 509) - 0.5f), el = 20f + 40f * h(i + (int) (c.t / period) * 5, 511);
            float[] p = new float[3];
            dir(az, el, p);
            float dist = c.R * (0.55f + 0.4f * h(i, 513));
            if (!c.visible(p[0], p[1], p[2], 0.3f)) continue;
            float tx = p[0] - r[0], ty = p[1] - r[1], tz = p[2] - r[2];
            float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz) + 1e-4f;
            float run = life * dist * 0.5f * speed;
            float fade = (float) Math.sin(Math.PI * life);
            streak(e, p[0] * dist + tx / tl * run, p[1] * dist + ty / tl * run, p[2] * dist + tz / tl * run,
                tx / tl * dist * 0.14f, ty / tl * dist * 0.14f, tz / tl * dist * 0.14f, dist * 0.004f, al(col, fade * c.vis));
        }
    }

    /** Fireflies: glowing motes drifting 3..28 blocks around the camera. */
    static void fireflies(Emitter e, SkyCtx c, int n, int col) {
        for (int i = 0; i < n; i++) {
            float a = h(i, 601) * TAU + sin(c.t * 0.2 + i) * 0.6f, r = 3f + 25f * h(i, 603);
            float x = r * cos(a), z = r * sin(a), y = -2f + 8f * h(i, 605) + 1.2f * sin(c.t * 0.7 + i * 1.7);
            float pulse = 0.35f + 0.65f * Math.max(0f, sin(c.t * (1.2 + h(i, 607)) + i * 2.3));
            e.push().translate(c.camX + x, c.camY + y, c.camZ + z);
            e.cube(0, 0, 0, 0.09f, al(col, pulse * c.vis), true);
            e.cube(0, 0, 0, 0.22f, al(col, pulse * 0.22f * c.vis), true);
            e.pop();
        }
    }

    /** Four-sided pyramid with apex up (mountains, spires). */
    static void pyramid(Emitter e, float w, float hgt, int col, boolean glow) {
        for (int k = 0; k < 4; k++) {
            float a0 = TAU * k / 4 + 0.785f, a1 = TAU * (k + 1) / 4 + 0.785f;
            e.quad(w * cos(a0), 0, w * sin(a0), w * cos(a1), 0, w * sin(a1), 0, hgt, 0, 0, hgt, 0, Math.abs(k - 1) == 1 ? col : mixDark(col), glow);
        }
    }

    static int mixDark(int col) { return com.tuneflow.core.color.Argb.mulRgb(col, 0.7f); }

    /** Zigzag bolt / vein from a to b with jitter; thickness th. */
    static void bolt(Emitter e, float ax, float ay, float az, float bx, float by, float bz, int segs, float jitter, float th, int col, int seed, double t) {
        float px = ax, py = ay, pz = az;
        for (int i = 1; i <= segs; i++) {
            float f = (float) i / segs;
            float j = i == segs ? 0 : jitter * (1f - f * 0.3f);
            float nx = ax + (bx - ax) * f + (h(i, seed) - 0.5f) * j + 0.15f * j * sin(t * 6 + i), ny = ay + (by - ay) * f + (h(i, seed + 1) - 0.5f) * j * 0.4f,
                  nz = az + (bz - az) * f + (h(i, seed + 2) - 0.5f) * j;
            e.line(px, py, pz, nx, ny, nz, th, col, true);
            px = nx; py = ny; pz = nz;
        }
    }
}
