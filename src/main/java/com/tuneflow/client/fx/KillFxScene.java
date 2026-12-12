package com.tuneflow.client.fx;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.fx.KillEffect;
import net.minecraft.client.gui.DrawContext;

/**
 * Draws the eight kill effects (original designs, 2D fills only) around a screen point.
 * {@code u} = pixels per world block at the target's depth, so effects scale with distance.
 * Everything is a pure function of (progress, seed): no state, no allocation.
 */
public final class KillFxScene {
    private DrawContext c;
    private float x, y, u, p, str, q;
    private int col, light, dark, seed, sw, sh;

    static float h(int i, int salt) {
        int v = i * 0x27D4EB2D + salt * 0x165667B1;
        v ^= v >>> 15; v *= 0x85EBCA6B; v ^= v >>> 13; v *= 0xC2B2AE35; v ^= v >>> 16;
        return (v & 0xFFFFFF) / (float) 0x1000000;
    }

    public void draw(DrawContext ctx, KillEffect e, int sw, int sh, float x, float y, float u, float progress,
                     int color, float strength, int seed, float quality) {
        this.c = ctx; this.sw = sw; this.sh = sh; this.x = x; this.y = y; this.u = Math.max(4f, Math.min(u, 220f));
        this.p = progress; this.str = strength; this.seed = seed; this.q = quality;
        this.col = Argb.opaque(color);
        this.light = Argb.lerp(col, 0xFFFFFFFF, 0.6f);
        this.dark = Argb.lerp(col, 0xFF000000, 0.55f);
        switch (e) {
            case LIGHTNING -> lightning();
            case CLAWS -> claws();
            case CHAINS -> chains();
            case FLAMES -> flames();
            case SHADOWS -> shadows();
            case GIANT_HAND -> giantHand();
            case VOID -> voidCollapse();
            case SHATTER -> shatter();
        }
    }

    // ------------------------------------------------------------------ helpers

    private int cA(int rgb, float a) { return Argb.withAlpha(rgb, Math.round(255f * Math.max(0f, Math.min(1f, a)))); }

    private void rect(float cx, float cy, float w, float hh, int color) {
        c.fill(Math.round(cx - w / 2), Math.round(cy - hh / 2), Math.round(cx + w / 2), Math.round(cy + hh / 2), color);
    }

    private void disc(float cx, float cy, float r, int color) {
        int ri = Math.max(1, Math.round(r));
        int step = Math.max(1, ri / 14);
        for (int dy = -ri; dy <= ri; dy += step) {
            int hw = (int) Math.sqrt((double) ri * ri - (double) dy * dy);
            c.fill(Math.round(cx) - hw, Math.round(cy) + dy, Math.round(cx) + hw, Math.round(cy) + dy + step, color);
        }
    }

    private void line(float x1, float y1, float x2, float y2, float th, int color) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = Math.max(Math.abs(dx), Math.abs(dy));
        int t = Math.max(1, Math.round(th));
        int n = Math.min(32, Math.max(1, (int) (len / t)));
        int dot = Math.max(t, (int) Math.ceil(len / n));
        for (int i = 0; i <= n; i++) {
            int px = Math.round(x1 + dx * i / n - dot / 2f), py = Math.round(y1 + dy * i / n - dot / 2f);
            c.fill(px, py, px + dot, py + dot, color);
        }
    }

    private static float ease(float t) { t = Math.max(0, Math.min(1, t)); return 1 - (1 - t) * (1 - t) * (1 - t); }
    private static float seg(float p, float a, float b) { return Math.max(0, Math.min(1, (p - a) / (b - a))); }
    private int count(int base) { return Math.max(4, Math.round(base * str * q)); }

    // ------------------------------------------------------------------ 1 lightning

    private void lightning() {
        float flash = p < 0.12f ? 1f - p / 0.12f : 0f;
        if (flash > 0) c.fill(0, 0, sw, sh, cA(light, flash * 0.35f * Math.min(1f, str)));
        float fade = 1f - seg(p, 0.12f, 0.7f);
        if (fade <= 0) { ringAndSparks(); return; }
        float bx = x + (h(seed, 1) - 0.5f) * u * 0.6f;
        int segs = 11;
        float px = bx, py = -u * 0.5f;
        float endY = y + u * 0.9f;
        for (int i = 1; i <= segs; i++) {
            float f = i / (float) segs;
            float nx = x + (h(seed * 31 + i, 2) - 0.5f) * u * 0.9f * (1f - f * 0.6f) + (bx - x) * (1f - f);
            float ny = -u * 0.5f + (endY + u * 0.5f) * f;
            float jitter = fade * (0.6f + str * 0.5f);
            line(px, py, nx, ny, 2f + u * 0.12f * jitter * 2f, cA(col, 0.22f * fade));
            line(px, py, nx, ny, 1f + u * 0.04f, cA(light, fade));
            if (i % 3 == 0 && i < segs) { // branch
                float bxx = nx + (h(seed + i, 3) - 0.5f) * u * 1.4f;
                line(nx, ny, bxx, ny + u * 0.5f, 1f, cA(light, fade * 0.6f));
            }
            px = nx; py = ny;
        }
        ringAndSparks();
    }

    private void ringAndSparks() {
        float f = seg(p, 0.1f, 0.9f);
        int n = count(16);
        for (int i = 0; i < n; i++) {
            float ang = h(i, 4) * 6.2832f, sp = 0.5f + h(i, 5);
            float r = f * u * 1.4f * sp;
            float a = (1f - f) * 0.9f;
            rect(x + (float) Math.cos(ang) * r, y + u * 0.8f + (float) Math.sin(ang) * r * 0.4f - f * u * 0.4f, 2, 2, cA(light, a));
        }
        float rr = ease(seg(p, 0.1f, 0.5f)) * u * 1.6f;
        int k = 24;
        for (int i = 0; i < k; i++) {
            double an = i * 2 * Math.PI / k;
            rect(x + (float) Math.cos(an) * rr, y + u * 0.9f + (float) Math.sin(an) * rr * 0.3f, 3, 2, cA(col, (1f - seg(p, 0.1f, 0.6f)) * 0.8f));
        }
    }

    // ------------------------------------------------------------------ 2 claws

    private void claws() {
        for (int i = 0; i < 3; i++) {
            float t = seg(p, i * 0.08f, i * 0.08f + 0.22f);
            if (t <= 0) continue;
            float fade = 1f - seg(p, 0.45f + i * 0.04f, 0.95f);
            if (fade <= 0) continue;
            float ox = (i - 1) * u * 0.55f;
            float x1 = x - u * 0.9f + ox, y1 = y - u * 1.1f, x2 = x + u * 0.5f + ox, y2 = y + u * 1.1f;
            float ex = x1 + (x2 - x1) * ease(t), ey = y1 + (y2 - y1) * ease(t);
            int steps = Math.round(18 * q) + 6;
            for (int s = 0; s <= steps; s++) {
                float f = s / (float) steps;
                float px = x1 + (ex - x1) * f, py = y1 + (ey - y1) * f;
                float w = (1f - Math.abs(f * 2f - 1f)) * u * 0.16f + 1f; // tapered at both ends
                rect(px, py, w + 3, w + 3, cA(col, 0.25f * fade * str));
                rect(px, py, w, w, cA(light, 0.95f * fade));
            }
        }
        int n = count(10);
        for (int i = 0; i < n; i++) {
            float f = seg(p, 0.1f, 0.8f);
            rect(x + (h(i, 6) - 0.5f) * u * 1.8f + f * (h(i, 7) - 0.5f) * u, y + (h(i, 8) - 0.5f) * u * 1.8f + f * u * 0.6f, 2, 2, cA(col, (1f - f) * 0.9f));
        }
    }

    // ------------------------------------------------------------------ 3 chains

    private void chains() {
        int n = 6;
        float close = ease(seg(p, 0.0f, 0.5f));
        float fade = 1f - seg(p, 0.75f, 1f);
        float drop = ease(seg(p, 0.55f, 0.9f)) * u * 2.2f;
        for (int i = 0; i < n; i++) {
            float ang = i * 6.2832f / n + h(seed, 9) * 0.5f;
            float r0 = u * (3.2f - 2.2f * close);
            float ex = x + (float) Math.cos(ang) * r0, ey = y + (float) Math.sin(ang) * r0 * 0.8f + drop;
            float sx = x + (float) Math.cos(ang) * u * 4f, sy = y + (float) Math.sin(ang) * u * 3.4f - u;
            int links = Math.round(8 * q) + 3;
            for (int k = 0; k <= links; k++) {
                float f = k / (float) links;
                float lx = sx + (ex - sx) * f, ly = sy + (ey - sy) * f + (float) Math.sin(f * 3.14) * u * 0.15f;
                float lw = Math.max(3f, u * 0.16f);
                if ((k & 1) == 0) rect(lx, ly, lw, lw * 0.6f, cA(col, fade * 0.95f));
                else rect(lx, ly, lw * 0.6f, lw, cA(light, fade * 0.9f));
            }
            disc(ex, ey, Math.max(2f, u * 0.1f), cA(light, fade));
        }
        if (p > 0.5f) disc(x, y + drop + u * 0.6f, u * 0.5f * (1f - fade * 0.3f), cA(dark, (1f - seg(p, 0.7f, 1f)) * 0.5f));
    }

    // ------------------------------------------------------------------ 4 flames

    private void flames() {
        int n = count(46);
        float groundY = y + u * 0.9f;
        for (int i = 0; i < n; i++) {
            float life = ((p * 1.4f) - h(i, 10) * 0.6f);
            if (life <= 0 || life >= 1) continue;
            float px = x + (h(i, 11) - 0.5f) * u * 1.2f + (float) Math.sin(life * 6 + i) * u * 0.1f;
            float py = groundY - life * u * (1.6f + 1.2f * h(i, 12));
            float size = Math.max(2f, u * 0.22f * (1f - life) * (0.6f + h(i, 13)));
            int cc = life < 0.3f ? Argb.lerp(0xFFFFE680, col, life / 0.3f) : Argb.lerp(col, 0xFF3A1208, (life - 0.3f) / 0.7f);
            rect(px, py, size + 2, size + 2, cA(cc, (1f - life) * 0.3f));
            rect(px, py, size, size, cA(cc, (1f - life) * 0.95f));
        }
        float glow = (float) Math.sin(Math.min(1f, p) * Math.PI);
        disc(x, groundY - u * 0.4f, u * 1.2f * glow, cA(col, 0.10f * str));
    }

    // ------------------------------------------------------------------ 5 shadows

    private void shadows() {
        float dissolve = seg(p, 0.15f, 0.8f);
        float a = (1f - dissolve) * 0.85f;
        if (a > 0.02f) {
            int cells = Math.round(10 * q) + 4;
            for (int i = 0; i < cells; i++) {
                float fy = i / (float) cells;
                float w = u * (fy < 0.25f ? 0.5f : 0.7f), hh = u * 1.9f / cells + 1;
                float rise = dissolve * u * (0.5f + h(i, 14));
                rect(x + (h(i, 15) - 0.5f) * dissolve * u * 0.8f, y - u * 0.95f + fy * u * 1.9f - rise, w, hh, cA(0xFF0A0510, a));
            }
        }
        int t = 6;
        for (int i = 0; i < t; i++) {
            float grow = ease(seg(p, 0.0f + i * 0.04f, 0.55f));
            float fade = 1f - seg(p, 0.7f, 1f);
            if (grow <= 0 || fade <= 0) continue;
            float bx = x + (i - (t - 1) / 2f) * u * 0.35f;
            int pts = Math.round(12 * q) + 4;
            for (int k = 0; k < pts; k++) {
                float f = k / (float) pts;
                if (f > grow) break;
                float wob = (float) Math.sin(f * 7 + p * 8 + i * 1.7f) * u * 0.25f * f;
                float s = Math.max(2f, u * 0.14f * (1f - f * 0.7f));
                rect(bx + wob, y + u * 0.95f - f * u * 2.6f, s + 2, s + 2, cA(col, 0.22f * fade * str));
                rect(bx + wob, y + u * 0.95f - f * u * 2.6f, s, s, cA(dark, 0.9f * fade));
            }
        }
    }

    // ------------------------------------------------------------------ 6 giant hand

    private void giantHand() {
        float down = ease(seg(p, 0.0f, 0.35f));
        float grip = ease(seg(p, 0.35f, 0.55f));
        float up = ease(seg(p, 0.65f, 1f));
        float top = -u * 4f;
        float hy = top + (y - u * 0.4f - top) * down - up * (y + u * 4f);
        float hw = u * 1.9f;
        float alpha = 1f - seg(p, 0.9f, 1f);
        int skin = col, edge = dark;
        // shadow on the target while the hand approaches
        disc(x, y + u * 0.95f, u * (0.4f + 0.6f * down), cA(0xFF000000, 0.35f * down * alpha));
        // palm
        rect(x, hy, hw, u * 1.3f, cA(edge, alpha));
        rect(x, hy, hw - 4, u * 1.3f - 4, cA(skin, alpha));
        // four fingers curling in: tips move inward and down as grip grows
        for (int i = 0; i < 4; i++) {
            float fx = x - hw / 2 + hw * (i + 0.5f) / 4f;
            float len = u * (1.5f - 0.4f * grip);
            float tipX = fx + (x - fx) * grip * 0.7f;
            float tipY = hy + u * 0.65f + len;
            for (int k = 0; k < 5; k++) {
                float f = k / 4f;
                float cx = fx + (tipX - fx) * f * f, cy = hy + u * 0.65f + (tipY - hy - u * 0.65f) * f;
                rect(cx, cy, hw / 4f - 3, len / 4f + 2, cA(edge, alpha));
                rect(cx, cy, hw / 4f - 6, len / 4f - 1, cA(Argb.lerp(skin, 0xFFFFFFFF, 0.08f * k), alpha));
            }
        }
        // thumb
        rect(x - hw / 2 - u * 0.2f, hy + u * 0.2f, u * 0.5f, u * 0.9f, cA(skin, alpha));
        if (grip > 0.9f && p < 0.65f) {
            int n = count(8);
            for (int i = 0; i < n; i++) rect(x + (h(i, 16) - 0.5f) * u * 2f, y + (h(i, 17) - 0.3f) * u * 1.5f, 2, 2, cA(light, 0.8f));
        }
    }

    // ------------------------------------------------------------------ 7 void

    private void voidCollapse() {
        float open = ease(seg(p, 0.0f, 0.4f));
        float collapse = ease(seg(p, 0.6f, 0.9f));
        float r = u * 1.1f * open * (1f - collapse);
        float cy = y;
        int rings = 5;
        for (int i = rings; i >= 1; i--) disc(x, cy, r * (1f + i * 0.28f), cA(col, 0.07f * str * (1f - collapse)));
        int n = count(40);
        for (int i = 0; i < n; i++) {
            float life = (p * 1.6f + h(i, 18)) % 1f;
            float ang = h(i, 19) * 6.2832f + life * 7f;
            float rad = u * 2.4f * (1f - life) * open;
            rect(x + (float) Math.cos(ang) * rad, cy + (float) Math.sin(ang) * rad * 0.6f, 2, 2, cA(i % 3 == 0 ? light : col, life * 0.9f * (1f - collapse)));
        }
        disc(x, cy, r, cA(0xFF000000, 0.95f));
        if (r > 2) {
            int k = 28;
            for (int i = 0; i < k; i++) {
                double an = i * 2 * Math.PI / k + p * 5;
                rect(x + (float) Math.cos(an) * r * 1.05f, cy + (float) Math.sin(an) * r * 1.05f, 3, 3, cA(light, 0.8f));
            }
        }
        if (p > 0.88f) c.fill(0, 0, sw, sh, cA(col, (1f - (p - 0.88f) / 0.12f) * 0.18f * str));
    }

    // ------------------------------------------------------------------ 8 shatter

    private void shatter() {
        float freeze = seg(p, 0.0f, 0.2f);
        float burst = seg(p, 0.2f, 1f);
        if (p < 0.25f) {
            float a = (p < 0.2f ? 0.55f : 0.55f * (1f - (p - 0.2f) / 0.05f));
            rect(x, y, u * 0.7f, u * 1.8f, cA(col, a * freeze));
            rect(x, y, u * 0.7f - 4, u * 1.8f - 4, cA(light, a * 0.5f * freeze));
            for (int i = 0; i < 5; i++) // crack lines
                line(x + (h(i, 20) - 0.5f) * u * 0.6f, y - u * 0.9f, x + (h(i, 21) - 0.5f) * u * 0.6f, y + u * 0.9f, 1f, cA(0xFFFFFFFF, freeze));
        }
        if (burst > 0) {
            int n = count(22);
            for (int i = 0; i < n; i++) {
                float ang = h(i, 22) * 6.2832f, sp = 0.6f + h(i, 23) * 1.4f;
                float t = burst;
                float px = x + (float) Math.cos(ang) * u * sp * 1.6f * t;
                float py = y + (float) Math.sin(ang) * u * sp * 1.2f * t + t * t * u * 1.8f;
                float s = Math.max(2f, u * 0.2f * (1f - t * 0.5f) * (0.5f + h(i, 24)));
                float a = 1f - t * t;
                int cc = (i & 1) == 0 ? col : light;
                rect(px, py, s * 1.4f, s * 0.7f, cA(cc, a * 0.95f));
                rect(px, py, s * 0.7f, s * 1.4f, cA(cc, a * 0.8f));
                if (h(i, 25) > 0.7f && ((int) (p * 20 + i) % 3) == 0) rect(px, py, 3, 3, cA(0xFFFFFFFF, a));
            }
        }
    }
}
