package com.tuneflow.core.render3d;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.fx.KillEffect;

/**
 * The eight kill effects as real 3D geometry (boxes, spheres, crystals, thick lines), built every frame from
 * (effect, age, seed). Origin = the victim's feet, +Y up. Pure Java: used by the in-world renderer, the menu
 * preview and the tests. Animation = rotation, movement, scaling and glow, all derived from {@code age}.
 */
public final class KillModels {
    private KillModels() {}

    static float rnd(int seed, int i) {
        int h = seed * 0x9E3779B1 + i * 0x85EBCA6B;
        h ^= h >>> 15; h *= 0x2C1B3C6D; h ^= h >>> 12; h *= 0x297A2D39; h ^= h >>> 15;
        return (h >>> 8) / (float) (1 << 24);
    }

    static float clamp01(float v) { return v < 0 ? 0 : Math.min(1, v); }
    static float smooth(float a, float b, float v) { float t = clamp01((v - a) / (b - a)); return t * t * (3 - 2 * t); }
    /** 0 -> 1 -> 0 envelope. */
    static float env(float p, float in, float out) { return smooth(0, in, p) * (1 - smooth(out, 1, p)); }

    /**
     * @param age      seconds since the kill, already multiplied by the speed setting
     * @param faceYaw  degrees; flat effects (claws, hand) turn towards this direction so they face the camera
     * @param strength 0.2..1.5 size/intensity multiplier
     */
    public static void build(Emitter e, KillEffect fx, double age, int color, float strength, int seed, float height, float faceYaw) {
        float p = clamp01((float) (age / fx.seconds));
        float s = Math.max(0.2f, strength);
        float h = Math.max(0.5f, height);
        switch (fx) {
            case LIGHTNING -> lightning(e, age, p, color, s, seed, h);
            case CLAWS -> claws(e, age, p, color, s, seed, h, faceYaw);
            case CHAINS -> chains(e, age, p, color, s, seed, h);
            case FLAMES -> flames(e, age, p, color, s, seed, h);
            case SHADOWS -> shadows(e, age, p, color, s, seed, h);
            case GIANT_HAND -> hand(e, age, p, color, s, seed, h, faceYaw);
            case VOID -> voidHole(e, age, p, color, s, seed, h);
            case SHATTER -> shatter(e, age, p, color, s, seed, h);
        }
    }

    // ------------------------------------------------------------------ lightning
    private static void lightning(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float on = 1 - smooth(0.28f, 0.62f, p);
        int bucket = (int) (age * 20);
        if (on > 0.02f) {
            float flick = 0.6f + 0.4f * rnd(seed, bucket * 7);
            e.push().alpha(on * flick);
            bolt(e, c, s, seed + bucket * 31, 0f, 0f, h, 1f);
            bolt(e, c, s * 0.5f, seed + bucket * 17 + 5, 0.15f, 0.1f, h * 0.9f, 0.55f);
            e.pop().alpha(1f);
        }
        // expanding shock ring on the ground
        float rp = smooth(0.02f, 0.5f, p);
        e.push().alpha(1 - smooth(0.4f, 0.85f, p));
        ring(e, 0.3f + 2.4f * rp * s, 18, 0.1f * s, 0.05f, Argb.lerp(c, 0xFFFFFFFF, 0.4f), true);
        e.pop().alpha(1f);
        // sparks thrown up from the body
        for (int i = 0; i < 12; i++) {
            float u = (float) ((age * 1.6 + rnd(seed, i)) % 1.0);
            float a = rnd(seed, i + 40) * 6.283f;
            float r = 0.2f + 0.7f * u;
            e.push().alpha((1 - u) * (1 - smooth(0.6f, 1f, p)));
            e.cube((float) Math.cos(a) * r, 0.2f + u * 1.8f * s, (float) Math.sin(a) * r, 0.09f * s * (1 - u * 0.5f), Argb.lerp(c, 0xFFFFFFFF, 0.6f), true);
            e.pop().alpha(1f);
        }
    }

    private static void bolt(Emitter e, int c, float s, int seed, float ox, float oz, float h, float bright) {
        float top = h + 7f;
        int n = 10;
        float px = ox + (rnd(seed, 90) - 0.5f) * 1.2f, pz = oz + (rnd(seed, 91) - 0.5f) * 1.2f, py = top;
        for (int i = 1; i <= n; i++) {
            float k = i / (float) n;
            float y = top * (1 - k);
            float amp = 1.1f * (1 - k) * (1 - k * 0.5f);
            float x = ox + (rnd(seed, i * 2) - 0.5f) * amp * 2, z = oz + (rnd(seed, i * 2 + 1) - 0.5f) * amp * 2;
            if (i == n) { x = ox; z = oz; y = 0; }
            e.line(px, py, pz, x, y, z, 0.34f * s * bright, Argb.withAlpha(c, 120), true);       // halo
            e.line(px, py, pz, x, y, z, 0.12f * s * bright, 0xFFFFFFFF, true);                    // core
            px = x; py = y; pz = z;
        }
    }

    static void ring(Emitter e, float r, int n, float th, float y, int col, boolean glow) {
        float seg = (float) (2 * Math.PI * r / n);
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            e.push().translate((float) Math.cos(a) * r, y, (float) Math.sin(a) * r).rotY((float) (-Math.toDegrees(a) - 90));
            e.box(0, 0, 0, th, th, seg * 1.05f, col, glow);
            e.pop();
        }
    }

    // ------------------------------------------------------------------ claws
    private static void claws(Emitter e, double age, float p, int c, float s, int seed, float h, float faceYaw) {
        e.push().translate(0, 0, 0).rotY(faceYaw);
        for (int k = 0; k < 3; k++) {
            float start = 0.04f + k * 0.11f;
            float grow = smooth(start, start + 0.2f, p);
            float fade = 1 - smooth(start + 0.3f, start + 0.55f, p);
            if (grow <= 0 || fade <= 0.01f) continue;
            float off = (k - 1) * 0.42f * s;
            int segs = 14;
            e.alpha(fade);
            float lx = 0, ly = 0, lz = 0; boolean first = true;
            for (int i = 0; i <= segs; i++) {
                float u = i / (float) segs;
                if (u > grow) break;
                float x = -0.9f * s + 1.8f * s * u + off;
                float y = h * 1.05f - u * h * 0.95f + (float) Math.sin(Math.PI * u) * 0.25f * s;
                float z = 0.05f * k;
                if (!first) {
                    float taper = (float) Math.sin(Math.PI * Math.min(1f, u * 1.02f));
                    e.line(lx, ly, lz, x, y, z, 0.2f * s * (0.25f + taper), Argb.withAlpha(c, 150), true);
                    e.line(lx, ly, lz, x, y, z, 0.07f * s * (0.25f + taper), 0xFFFFFFFF, true);
                }
                lx = x; ly = y; lz = z; first = false;
            }
            e.alpha(1f);
        }
        e.pop();
    }

    // ------------------------------------------------------------------ chains
    private static void chains(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float in = smooth(0f, 0.25f, p), out = 1 - smooth(0.78f, 1f, p);
        e.alpha(out);
        int links = 16;
        for (int ch = 0; ch < 3; ch++) {
            for (int i = 0; i < links; i++) {
                float u = i / (float) links;
                double a = age * 1.8 + ch * 2.094 + u * 7.0;
                float rad = (1.5f - 1.0f * in) * s * (0.8f + 0.3f * (float) Math.sin(u * 5 + age));
                float y = u * h * 1.25f * in + 0.05f;
                float x = (float) Math.cos(a) * rad, z = (float) Math.sin(a) * rad;
                e.push().translate(x, y, z).rotY((float) (-Math.toDegrees(a))).rotZ(30f).rotX(i % 2 == 0 ? 0f : 90f);
                e.box(0, 0, 0, 0.26f * s, 0.07f * s, 0.14f * s, c, false);
                e.box(0, 0, 0, 0.30f * s, 0.045f * s, 0.18f * s, Argb.lerp(c, 0xFFFFFFFF, 0.35f), false);
                e.pop();
            }
        }
        // glowing manacle ring where the chains close in
        e.push().translate(0, h * 0.5f, 0).rotX((float) (age * 40));
        ring(e, 0.6f * s * (1.6f - in), 14, 0.05f, 0, Argb.withAlpha(c, 200), true);
        e.pop();
        e.alpha(1f);
    }

    // ------------------------------------------------------------------ flames
    private static void flames(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float amt = env(p, 0.12f, 0.75f);
        int n = 30;
        for (int i = 0; i < n; i++) {
            float sp = 0.6f + 0.7f * rnd(seed, i);
            float u = (float) ((age * sp + rnd(seed, i + 50)) % 1.0);
            double a = rnd(seed, i + 100) * 6.283 + age * 1.6;
            float r = (0.15f + 0.65f * rnd(seed, i + 150)) * s * (1 - u * 0.4f);
            float y = u * h * 1.35f;
            float size = (0.34f * (1 - u) + 0.05f) * s;
            int col = Argb.lerp(0xFFFFE070, c, smooth(0f, 0.85f, u));
            e.push().translate((float) Math.cos(a) * r, y, (float) Math.sin(a) * r).rotY((float) (age * 120 + i * 37)).rotX(25f);
            e.alpha(amt * (1 - u * u));
            e.cube(0, 0, 0, size, col, true);
            e.pop();
        }
        e.alpha(1f);
        // scorched disc under the corpse
        e.push().alpha(amt * 0.8f);
        e.box(0, 0.02f, 0, 1.6f * s, 0.03f, 1.6f * s, 0xFF1A0E08, false);
        e.pop().alpha(1f);
    }

    // ------------------------------------------------------------------ shadows
    private static void shadows(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float amt = env(p, 0.18f, 0.78f);
        e.alpha(amt);
        // pool of darkness
        e.box(0, 0.02f, 0, 2.2f * s, 0.03f, 2.2f * s, 0xFF0A0612, false);
        // the shade: a tapering, swaying tower of cubes with glowing eyes
        int parts = 8;
        float rise = smooth(0f, 0.4f, p);
        for (int i = 0; i < parts; i++) {
            float u = i / (float) (parts - 1);
            float w = (0.9f - 0.6f * u) * s * 0.7f;
            float sway = (float) Math.sin(age * 3 + u * 3) * 0.12f * u;
            e.push().translate(sway, 0.15f + u * h * 1.2f * rise, 0).rotY((float) (age * 30 + u * 60));
            e.box(0, 0, 0, w, h * 0.17f, w, Argb.lerp(0xFF120A22, c, 0.25f * (1 - u)), false);
            e.pop();
        }
        float hy = 0.15f + h * 1.2f * rise + h * 0.12f;
        e.box(-0.11f * s, hy, 0.22f * s, 0.1f * s, 0.06f * s, 0.05f, 0xFFFFFFFF, true);
        e.box(0.11f * s, hy, 0.22f * s, 0.1f * s, 0.06f * s, 0.05f, c, true);
        // tendrils
        for (int i = 0; i < 6; i++) {
            double a = i * 1.047 + age * 0.9;
            float len = (0.7f + 0.5f * rnd(seed, i)) * s * rise;
            float px = 0, py = 0.05f, pz = 0;
            for (int k = 1; k <= 6; k++) {
                float u = k / 6f;
                float x = (float) Math.cos(a + u * 1.2) * len * 1.6f * u;
                float z = (float) Math.sin(a + u * 1.2) * len * 1.6f * u;
                float y = 0.05f + (float) Math.sin(u * Math.PI) * h * 0.7f * (0.6f + 0.4f * rnd(seed, i + 9));
                e.line(px, py, pz, x, y, z, 0.12f * s * (1 - u * 0.7f), Argb.lerp(0xFF1A0E30, c, 0.5f), k > 3);
                px = x; py = y; pz = z;
            }
        }
        e.alpha(1f);
    }

    // ------------------------------------------------------------------ giant hand
    private static void hand(Emitter e, double age, float p, int c, float s, int seed, float h, float faceYaw) {
        float descend = smooth(0f, 0.34f, p), grip = smooth(0.3f, 0.5f, p), lift = smooth(0.58f, 1f, p);
        float y = (1 - descend) * (h + 6f) + lift * (h + 6f) + 0.05f;
        float fade = 1 - smooth(0.82f, 1f, p);
        float k = 1.9f * s;
        e.alpha(fade);
        // shadow on the ground grows as the hand comes down
        e.push().alpha(fade * 0.6f * descend);
        e.box(0, 0.02f, 0, 2.6f * s * (0.5f + descend * 0.5f), 0.02f, 2.6f * s * (0.5f + descend * 0.5f), 0xFF050505, false);
        e.pop().alpha(fade);
        e.push().translate(0, y + 0.4f * k, 0).rotY(faceYaw).scale(k);
        // forearm rising out of the sky, palm facing down
        e.box(0, 2.4f, -0.25f, 0.5f, 4.8f, 0.5f, Argb.lerp(c, 0xFF000000, 0.35f), false);
        e.box(0, 0.05f, 0, 0.9f, 0.28f, 0.9f, c, false);                                    // palm
        float curl = grip * 75f;
        for (int f = 0; f < 4; f++) {
            float x = -0.33f + f * 0.22f;
            float len = f == 1 || f == 2 ? 0.5f : 0.42f;
            e.push().translate(x, 0.05f, 0.45f).rotX(curl);
            e.box(0, -0.02f, len / 2, 0.19f, 0.2f, len, c, false);
            e.translate(0, 0, len).rotX(curl * 0.9f);
            e.box(0, -0.02f, 0.18f, 0.17f, 0.18f, 0.36f, Argb.lerp(c, 0xFFFFFFFF, 0.12f), false);
            e.pop();
        }
        e.push().translate(-0.5f, 0.05f, 0.1f).rotY(-40f + grip * 30f).rotX(curl * 0.5f);
        e.box(0, 0, 0.22f, 0.2f, 0.2f, 0.44f, c, false);                                      // thumb
        e.pop();
        e.box(0, -0.12f, 0, 0.5f, 0.04f, 0.5f, Argb.withAlpha(c, 200), true);                // glow under the palm
        e.pop();
        // shock wave when it grabs
        float sw = smooth(0.32f, 0.7f, p);
        if (sw > 0 && sw < 1) {
            e.alpha(fade * (1 - sw));
            ring(e, 0.4f + 2.6f * sw * s, 20, 0.1f * s, 0.05f, c, true);
        }
        e.alpha(1f);
    }

    // ------------------------------------------------------------------ void
    private static void voidHole(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float grow = smooth(0f, 0.3f, p), collapse = 1 - smooth(0.82f, 1f, p);
        float r = 0.75f * s * grow * collapse;
        float cy = h * 0.55f;
        if (r < 0.02f) return;
        e.push().translate(0, cy, 0);
        e.push().rotY((float) (age * 25));
        e.sphere(r, 6, 10, 0xFF050008, false);
        e.pop();
        e.push().alpha(0.35f * collapse).sphere(r * 1.25f, 5, 8, c, true).pop();
        // accretion disc: two counter-rotating rings of glowing cubes, tilted
        for (int ringI = 0; ringI < 2; ringI++) {
            e.push().rotX(70f + ringI * 12f).rotY((float) (age * (140 + ringI * 60) * (ringI == 0 ? 1 : -1)));
            float rr = r * (1.7f + ringI * 0.55f);
            for (int i = 0; i < 20; i++) {
                double a = i * 6.2832 / 20;
                e.push().translate((float) Math.cos(a) * rr, 0, (float) Math.sin(a) * rr).rotY((float) (-Math.toDegrees(a)));
                e.cube(0, 0, 0, 0.1f * s, Argb.lerp(c, 0xFFFFFFFF, 0.2f * (i % 3)), true);
                e.pop();
            }
            e.pop();
        }
        // debris sucked into the hole
        for (int i = 0; i < 18; i++) {
            float u = (float) ((age * 0.7 + rnd(seed, i)) % 1.0);
            double a = rnd(seed, i + 30) * 6.283 + u * 5.0;
            float rad = (2.2f * s) * (1 - u) + r * 0.5f;
            float yy = ((rnd(seed, i + 60) - 0.5f) * h) * (1 - u);
            e.push().alpha(collapse * (1 - u * 0.4f));
            e.cube((float) Math.cos(a) * rad, yy, (float) Math.sin(a) * rad, 0.14f * s * (1 - u * 0.6f), Argb.lerp(c, 0xFF000000, 0.4f), i % 2 == 0);
            e.pop().alpha(1f);
        }
        e.pop();
    }

    // ------------------------------------------------------------------ shatter
    private static void shatter(Emitter e, double age, float p, int c, float s, int seed, float h) {
        float flash = 1 - smooth(0f, 0.16f, p);
        if (flash > 0.02f) {
            e.push().translate(0, h * 0.5f, 0).alpha(flash * 0.8f).sphere(0.5f * s + 1.0f * s * (1 - flash), 5, 8, 0xFFFFFFFF, true).pop().alpha(1f);
        }
        float fade = 1 - smooth(0.7f, 1f, p);
        float t = (float) age;
        for (int i = 0; i < 20; i++) {
            float a = rnd(seed, i) * 6.283f, up = 0.4f + 1.6f * rnd(seed, i + 20), out = 0.6f + 1.8f * rnd(seed, i + 40);
            float x = (float) Math.cos(a) * out * t, z = (float) Math.sin(a) * out * t;
            float y = h * 0.5f + up * t * 2.0f - 4.2f * t * t;
            if (y < 0.05f) y = 0.05f;
            float sz = (0.12f + 0.16f * rnd(seed, i + 60)) * s;
            e.push().translate(x, y, z).rotY(t * (120 + 200 * rnd(seed, i + 80))).rotX(t * (90 + 240 * rnd(seed, i + 85)));
            e.alpha(fade);
            e.diamond(sz * 0.6f, sz, sz * 0.6f, Argb.lerp(c, 0xFFFFFFFF, 0.25f * (i % 3)), i % 4 == 0);
            e.pop();
        }
        e.alpha(1f);
    }
}
