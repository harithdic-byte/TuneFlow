package com.tuneflow.client.hud;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyPreset;
import net.minecraft.client.gui.DrawContext;

/**
 * Draws the procedural sky looks of {@link SkyPreset} in screen space (original designs, only 2D fills,
 * no textures or shaders). Everything is a pure function of time so there is no per-frame state or allocation.
 * Honest limit: it is an overlay, so terrain in front of the sky does not occlude it; strength fades with
 * pitch/sky exposure (see SkyModel) to stay unobtrusive.
 */
public final class SkyScene {
    private static final String CODE = "01<>/\\|+*=#$%&";

    private DrawContext c;
    private int sw, sh;
    private float k, t, yaw, pitch, q;
    private int l1, l2, top, hor;

    /** Deterministic hash -> 0..1. */
    static float h(int i, int salt) {
        int x = i * 0x27D4EB2D + salt * 0x165667B1;
        x ^= x >>> 15; x *= 0x85EBCA6B; x ^= x >>> 13; x *= 0xC2B2AE35; x ^= x >>> 16;
        return (x & 0xFFFFFF) / (float) 0x1000000;
    }

    /** Resolve colours for the active preset (custom colours come from settings, "music" follows the album). */
    public static SkyPreset resolve(TuneFlowSettings s) { return SkyPreset.byId(s.skyPreset); }

    public void draw(DrawContext ctx, int sw, int sh, SkyPreset p, TuneFlowSettings s, float strength,
                     double time, float yaw, float pitch, float beat, int accent, int secondary, float quality) {
        if (strength < 0.01f) return;
        this.c = ctx; this.sw = sw; this.sh = sh; this.k = strength; this.yaw = yaw; this.pitch = pitch;
        this.t = (float) (time * s.skySpeed); this.q = quality;
        boolean custom = SkyPreset.CUSTOM_ID.equals(p.id);
        this.top = custom ? s.customTop : p.top;
        this.hor = custom ? s.customHorizon : p.horizon;
        this.l1 = p.followAccent ? accent : (custom ? s.customLight1 : p.light1);
        this.l2 = p.followAccent ? secondary : (custom ? s.customLight2 : p.light2);
        this.l1 = Argb.opaque(l1); this.l2 = Argb.opaque(l2);
        this.top = Argb.opaque(top); this.hor = Argb.opaque(hor);
        float pulse = 1f + 0.35f * beat;

        // base colour wash: zenith colour fading into the horizon colour, covers the view like a tinted sky
        int a1 = Math.round(255f * Math.min(0.62f, 0.50f * k));
        int a2 = Math.round(255f * Math.min(0.50f, 0.34f * k));
        c.fillGradient(0, 0, sw, sh / 2, Argb.withAlpha(top, a1), Argb.withAlpha(Argb.lerp(top, hor, 0.6f), a1));
        c.fillGradient(0, sh / 2, sw, sh, Argb.withAlpha(Argb.lerp(top, hor, 0.6f), a1), Argb.withAlpha(hor, a2));

        SkyPreset.Layer layer = p.layer;
        switch (layer) {
            case MOON -> { moon(); shooting(1); }
            case ECLIPSE -> eclipse();
            case RETRO_SUN -> retroSun();
            case PLANET, RINGED_PLANET -> planet(layer == SkyPreset.Layer.RINGED_PLANET);
            case METEORS -> shooting(Math.max(3, Math.round(7 * q)));
            case WARP -> warp();
            case FIREFLIES -> orbs(18, 0.8f, true);
            case ORBS -> orbs(26, 1f, false);
            case CODE_RAIN -> codeRain();
            case LAVA -> lava();
            case FIREWORKS -> fireworks();
            case GRID -> grid();
            case VORTEX -> { if (!com.tuneflow.client.render3d.World3D.skyActive() || !p.id.equals("black_hole")) vortex(); }
            case CLOUDS -> clouds(p.lightning);
            case SILK -> silk();
            case PULSAR -> pulsar(pulse);
            case RIFT -> rift();
            case TWIN_SUNS -> twinSuns();
            case SUPERNOVA -> supernova(pulse);
            case CITY -> city();
            case SHARDS -> shards();
            case PLASMA -> plasma();
            case KALEIDO -> kaleido();
            case GALAXY -> galaxy();
            case WATERCOLOR -> watercolor();
            case PRISM -> prism();
            case BEAMS -> beams();
            default -> { }
        }
        if (p.lightning) lightning();

        TuneFlowSettings.SkyPresetWeather w = s.weather;
        SkyPreset.Weather wt = w == TuneFlowSettings.SkyPresetWeather.PRESET
            ? (custom ? parseWeather(s.customWeather) : p.weather)
            : SkyPreset.Weather.valueOf(w.name());
        weather(wt, s.weatherAmount);
    }

    private static SkyPreset.Weather parseWeather(String n) {
        try { return SkyPreset.Weather.valueOf(n); } catch (RuntimeException e) { return SkyPreset.Weather.NONE; }
    }

    // ------------------------------------------------------------------ primitives

    private int col(int rgb, float a) { return Argb.withAlpha(rgb, Math.round(255f * Math.max(0f, Math.min(1f, a * k)))); }

    private int px(float u, float parallax) {
        return Math.floorMod(Math.round(u * sw - yaw * (sw / 90f) * parallax), sw);
    }

    private int py(float v) { return Math.round(v * sh - (pitch + 45f) * 0.6f); }

    private void disc(float cx, float cy, float r, int color, float a) {
        int ri = Math.max(1, Math.round(r));
        int step = Math.max(1, ri / 18);
        int colr = col(color, a);
        for (int dy = -ri; dy <= ri; dy += step) {
            int hw = (int) Math.sqrt((double) ri * ri - (double) dy * dy);
            c.fill(Math.round(cx) - hw, Math.round(cy) + dy, Math.round(cx) + hw, Math.round(cy) + dy + step, colr);
        }
    }

    private void glowDisc(float cx, float cy, float r, int color, float a) {
        int layers = q > 0.7f ? 5 : 3;
        for (int i = layers; i >= 1; i--) disc(cx, cy, r * (1f + i * 0.45f), color, a * 0.14f / i * layers * 0.5f);
        disc(cx, cy, r, color, a);
    }

    private void line(float x1, float y1, float x2, float y2, int th, int color, float a) {
        float dx = x2 - x1, dy = y2 - y1;
        float len = Math.max(Math.abs(dx), Math.abs(dy));
        int n = Math.min(28, Math.max(1, (int) (len / Math.max(1, th))));
        int dot = Math.max(th, (int) Math.ceil(len / n)); // long lines get chunkier dots instead of unbounded fills
        int cc = col(color, a);
        for (int i = 0; i <= n; i++) {
            int x = Math.round(x1 + dx * i / n), y = Math.round(y1 + dy * i / n);
            c.fill(x, y, x + dot, y + dot, cc);
        }
    }

    private void ring(float cx, float cy, float r, int color, float a) {
        int n = Math.max(12, Math.min(48, Math.round(r / 2)));
        int cc = col(color, a);
        for (int i = 0; i < n; i++) {
            double an = i * 2 * Math.PI / n;
            int x = Math.round(cx + (float) Math.cos(an) * r), y = Math.round(cy + (float) Math.sin(an) * r);
            c.fill(x, y, x + 2, y + 2, cc);
        }
    }

    // ------------------------------------------------------------------ layers

    private void moon() {
        float cx = px(0.72f, 0.25f), cy = py(0.17f);
        glowDisc(cx, cy, sh * 0.045f, 0xFFF4DC, 0.9f);
        disc(cx - sh * 0.012f, cy - sh * 0.008f, sh * 0.012f, 0xCDBFA0, 0.35f);
        disc(cx + sh * 0.014f, cy + sh * 0.012f, sh * 0.008f, 0xCDBFA0, 0.30f);
    }

    private void eclipse() {
        float cx = px(0.5f, 0.2f), cy = py(0.22f), r = sh * 0.07f;
        for (int i = 6; i >= 1; i--) disc(cx, cy, r * (1f + i * 0.22f), l1, 0.05f + 0.01f * (7 - i));
        ring(cx, cy, r * 1.08f, l2, 0.8f);
        disc(cx, cy, r, 0x000000, 1f);
    }

    private void retroSun() {
        float cx = px(0.5f, 0.15f), cy = py(0.36f), r = sh * 0.14f;
        int ri = Math.round(r);
        for (int dy = -ri; dy <= ri; dy += 2) {
            float f = (dy + ri) / (2f * ri);
            int stripe = (int) ((dy + ri) / 6f);
            if (f > 0.45f && (stripe % 2 == 0) && ((f - 0.45f) * 6f + (t * 0.3f) % 1f) % 1f > 0.35f + (1f - f) * 0.5f) continue;
            int hw = (int) Math.sqrt((double) ri * ri - (double) dy * dy);
            int rowColor = Argb.lerp(l1, l2, f);
            c.fill(Math.round(cx) - hw, Math.round(cy) + dy, Math.round(cx) + hw, Math.round(cy) + dy + 2, col(rowColor, 0.95f));
        }
        c.fillGradient(0, Math.round(cy + r), sw, Math.round(cy + r * 1.6f), col(l2, 0.35f), col(l2, 0f));
    }

    private void planet(boolean rings) {
        float cx = px(0.28f, 0.12f), cy = py(0.25f), r = sh * 0.09f;
        int ri = Math.round(r);
        if (rings) ringEllipse(cx, cy, r * 1.9f, r * 0.45f, 0.35f, true);
        for (int dy = -ri; dy <= ri; dy += 2) {
            int hw = (int) Math.sqrt((double) ri * ri - (double) dy * dy);
            float band = 0.5f + 0.5f * (float) Math.sin(dy * 0.35);
            c.fill(Math.round(cx) - hw, Math.round(cy) + dy, Math.round(cx) + hw, Math.round(cy) + dy + 2,
                col(Argb.lerp(l1, 0x3A2A1A, 0.25f + 0.35f * band + (dy + ri) / (4f * ri)), 0.92f));
        }
        if (rings) ringEllipse(cx, cy, r * 1.9f, r * 0.45f, 0.35f, false);
    }

    private void ringEllipse(float cx, float cy, float rx, float ry, float tilt, boolean back) {
        int n = Math.round(60 * q) + 16;
        for (int i = 0; i < n; i++) {
            double an = i * 2 * Math.PI / n;
            boolean isBack = Math.sin(an) < 0;
            if (isBack != back) continue;
            float x = (float) Math.cos(an) * rx, y = (float) Math.sin(an) * ry;
            float rx2 = x * (float) Math.cos(tilt) - y * (float) Math.sin(tilt), ry2 = x * (float) Math.sin(tilt) + y * (float) Math.cos(tilt);
            c.fill(Math.round(cx + rx2), Math.round(cy + ry2), Math.round(cx + rx2) + 2, Math.round(cy + ry2) + 2, col(l2, 0.8f));
        }
    }

    private void shooting(int count) {
        for (int i = 0; i < count; i++) {
            float period = 5.5f + h(i, 1) * 4f;
            float ph = ((t + h(i, 2) * period) % period) / period;
            if (ph > 0.22f) continue;
            float f = ph / 0.22f;
            float sx = h(i, 3) * sw * 0.8f + sw * 0.1f, sy = h(i, 4) * sh * 0.25f;
            float len = sw * 0.16f;
            float x = sx + f * len * 1.2f, y = sy + f * len * 0.55f;
            float a = (float) Math.sin(f * Math.PI);
            line(x - len * 0.3f, y - len * 0.14f, x, y, 2, l2, a * 0.5f);
            line(x - len * 0.12f, y - len * 0.055f, x, y, 2, 0xFFFFFF, a);
        }
    }

    private void warp() {
        int n = Math.round(22 * q) + 6;
        float cx = sw / 2f, cy = sh * 0.42f;
        for (int i = 0; i < n; i++) {
            float ang = h(i, 5) * 6.2832f;
            float ph = (t * 0.5f * (0.6f + h(i, 6)) + h(i, 7)) % 1f;
            float r0 = sh * 0.04f + ph * ph * sw * 0.6f, r1 = r0 + ph * sh * 0.14f + 2;
            line(cx + (float) Math.cos(ang) * r0, cy + (float) Math.sin(ang) * r0 * 0.7f,
                cx + (float) Math.cos(ang) * r1, cy + (float) Math.sin(ang) * r1 * 0.7f, 3, ph > 0.6f ? 0xFFFFFF : l1, 0.25f + ph * 0.7f);
        }
    }

    private void orbs(int base, float spd, boolean glowy) {
        int n = Math.round(base * q) + 4;
        for (int i = 0; i < n; i++) {
            float ph = (t * 0.06f * spd * (0.5f + h(i, 8)) + h(i, 9)) % 1f;
            float x = px(h(i, 10), 0.4f) + (float) Math.sin(t * 0.6 + i) * 6f;
            float y = sh * (1f - ph);
            float a = (float) Math.sin(ph * Math.PI) * (0.5f + 0.5f * (float) Math.sin(t * 2 + i * 1.7f));
            float r = 1.5f + h(i, 11) * 3f;
            int color = (i & 1) == 0 ? l1 : l2;
            disc(x, y, r * 2.2f, color, a * 0.18f);
            disc(x, y, r, glowy ? 0xFFF2B0 : color, a * 0.9f);
        }
    }

    private void codeRain() {
        int cols = Math.round(26 * q) + 6;
        for (int i = 0; i < cols; i++) {
            int x = Math.round((i + 0.5f) * sw / cols);
            float sp = 0.18f + h(i, 12) * 0.25f;
            float head = ((t * sp + h(i, 13)) % 1.3f) * sh * 1.2f - sh * 0.1f;
            int len = 5 + (int) (h(i, 14) * 6);
            for (int j = 0; j < len; j++) {
                int y = Math.round(head - j * 9);
                if (y < -9 || y > sh) continue;
                int chIdx = (int) ((h(i * 31 + j, 15) * 997 + (long) (t * 4 + j * 3) * (j == 0 ? 1 : 0)) % CODE.length());
                float a = 1f - j / (float) len;
                Ui.text(c, String.valueOf(CODE.charAt(Math.floorMod(chIdx, CODE.length()))), x, y, col(j == 0 ? l2 : l1, a * 0.8f), false);
            }
        }
    }

    private void lava() {
        int veins = q > 0.7f ? 3 : 2;
        for (int v = 0; v < veins; v++) {
            float y0 = sh * (0.1f + 0.8f * h(v, 16));
            float px0 = 0, py0 = y0;
            int seg = 9;
            for (int i = 1; i <= seg; i++) {
                float x = sw * i / seg;
                float y = y0 + (float) Math.sin(i * 0.55 + v * 2 + t * 0.4) * sh * 0.06f + (float) Math.sin(i * 1.3 + t * 0.7 + v) * sh * 0.02f;
                float heat = 0.5f + 0.5f * (float) Math.sin(t * 1.3 + v + i * 0.2);
                line(px0, py0, x, y, 5, Argb.lerp(l1, l2, heat), 0.25f + 0.35f * heat);
                if (heat > 0.45f) line(px0, py0, x, y, 3, l2, 0.6f * heat);
                px0 = x; py0 = y;
            }
        }
    }

    private void fireworks() {
        for (int b = 0; b < 4; b++) {
            float period = 3.2f + b * 0.7f;
            float ph = ((t + b * 1.3f) % period) / period;
            if (ph > 0.7f) continue;
            float f = ph / 0.7f;
            int seed = (int) ((t + b * 1.3f) / period) * 7 + b;
            float cx = sw * (0.15f + 0.7f * h(seed, 17)), cy = sh * (0.1f + 0.3f * h(seed, 18));
            int color = Argb.lerp(l1, l2, h(seed, 19));
            int sparks = Math.round(18 * q) + 6;
            float r = f * sh * 0.22f;
            for (int i = 0; i < sparks; i++) {
                double an = i * 2 * Math.PI / sparks;
                float x = cx + (float) Math.cos(an) * r, y = cy + (float) Math.sin(an) * r + f * f * sh * 0.05f;
                int sz = 2;
                c.fill(Math.round(x), Math.round(y), Math.round(x) + sz, Math.round(y) + sz, col(color, (1f - f) * 0.95f));
            }
            if (f < 0.12f) glowDisc(cx, cy, 3, 0xFFFFFF, 1f - f / 0.12f);
        }
    }

    private void grid() {
        int cols = 14;
        for (int i = 0; i < cols; i++) {
            int x = px(i / (float) cols, 0.3f);
            c.fillGradient(x, 0, x + 1, sh, col(l1, 0f), col(l1, 0.22f));
        }
        int rows = 8;
        for (int j = 0; j < rows; j++) {
            int y = Math.round(sh * (0.08f + 0.1f * j * (0.6f + j * 0.12f)));
            c.fill(0, y, sw, y + 1, col(l1, 0.14f));
        }
        float scan = (t * 0.15f) % 1f;
        int sy = Math.round(sh * (1f - scan));
        c.fillGradient(0, sy - 10, sw, sy, col(l2, 0f), col(l2, 0.35f));
        c.fill(0, sy, sw, sy + 1, col(l2, 0.7f));
        int blink = Math.round(18 * q);
        for (int i = 0; i < blink; i++) {
            if (((int) (t * 2 + i * 3) % 5) != 0) continue;
            int x = px(h(i, 20), 0.3f), y = Math.round(sh * h(i, 21));
            c.fill(x, y, x + 6, y + 4, col(l2, 0.45f));
        }
    }

    private void vortex() {
        float cx = px(0.5f, 0.2f), cy = sh * 0.34f;
        int n = Math.round(160 * q) + 30;
        for (int i = 0; i < n; i++) {
            float f = i / (float) n;
            float ang = f * 18f - t * 0.6f * (1.4f - f);
            float r = sh * 0.04f + f * sh * 0.34f;
            float x = cx + (float) Math.cos(ang) * r * 1.5f, y = cy + (float) Math.sin(ang) * r * 0.5f;
            c.fill(Math.round(x), Math.round(y), Math.round(x) + 2, Math.round(y) + 2, col(Argb.lerp(l1, l2, f), 0.35f + 0.5f * (1f - f)));
        }
        disc(cx, cy, sh * 0.035f, 0x000000, 1f);
    }

    private void clouds(boolean dark) {
        int n = Math.round(7 * q) + 3;
        for (int i = 0; i < n; i++) {
            float y = sh * (0.05f + 0.35f * h(i, 22));
            float w = sw * (0.22f + 0.2f * h(i, 23)), hh = sh * (0.03f + 0.03f * h(i, 24));
            float x = ((t * (8f + 6f * h(i, 25)) + h(i, 26) * (sw + w * 2)) % (sw + w * 2)) - w;
            int color = dark ? Argb.lerp(0x10141C, l1, 0.08f) : Argb.lerp(l1, hor, 0.3f);
            for (int s2 = 0; s2 < 4; s2++) {
                float sc = 1f - s2 * 0.18f;
                c.fill(Math.round(x + w * (1 - sc) / 2), Math.round(y + s2 * hh * 0.18f), Math.round(x + w * (1 + sc) / 2), Math.round(y + hh * sc + s2 * hh * 0.18f), col(color, dark ? 0.35f : 0.2f));
            }
        }
    }

    private void silk() {
        for (int r = 0; r < 3; r++) {
            int color = r == 1 ? l2 : l1;
            int strips = Math.round(40 * q) + 10;
            for (int i = 0; i < strips; i++) {
                float f = i / (float) strips;
                float y = sh * (0.18f + 0.17f * r) + (float) Math.sin(f * 7 + t * 0.4 + r * 2) * sh * 0.07f;
                int x = Math.round(f * sw);
                c.fillGradient(x, Math.round(y - sh * 0.05f), x + sw / strips + 1, Math.round(y), col(color, 0f), col(color, 0.35f));
                c.fillGradient(x, Math.round(y), x + sw / strips + 1, Math.round(y + sh * 0.05f), col(color, 0.35f), col(color, 0f));
            }
        }
    }

    private void pulsar(float pulse) {
        float cx = px(0.5f, 0.2f), cy = sh * 0.26f;
        glowDisc(cx, cy, 4 * pulse, l2, 1f);
        float ang = t * 0.7f;
        for (int s2 = 0; s2 < 2; s2++) {
            float a2 = ang + s2 * 3.1416f;
            line(cx, cy, cx + (float) Math.cos(a2) * sw * 0.6f, cy + (float) Math.sin(a2) * sw * 0.6f, 3, l1, 0.25f);
            line(cx, cy, cx + (float) Math.cos(a2) * sw * 0.3f, cy + (float) Math.sin(a2) * sw * 0.3f, 1, 0xFFFFFF, 0.6f);
        }
        for (int i = 0; i < 3; i++) {
            float f = ((t * 0.25f + i / 3f) % 1f);
            ring(cx, cy, 6 + f * sh * 0.45f, l1, (1f - f) * 0.5f);
        }
    }

    private void rift() {
        float x0 = sw * 0.2f, y0 = sh * 0.05f;
        float px0 = x0, py0 = y0;
        int seg = 12;
        for (int i = 1; i <= seg; i++) {
            float f = i / (float) seg;
            float x = sw * (0.2f + 0.6f * f) + (h(i, 27) - 0.5f) * sw * 0.06f;
            float y = sh * (0.05f + 0.55f * f) + (float) Math.sin(f * 5 + t) * sh * 0.02f;
            float pu = 0.6f + 0.4f * (float) Math.sin(t * 2 + i);
            line(px0, py0, x, y, 5, l1, 0.18f * pu);
            line(px0, py0, x, y, 3, l2, 0.45f * pu);
            line(px0, py0, x, y, 1, 0xFFFFFF, 0.95f);
            px0 = x; py0 = y;
        }
    }

    private void twinSuns() {
        glowDisc(px(0.35f, 0.15f), sh * 0.34f, sh * 0.07f, l1, 0.95f);
        glowDisc(px(0.62f, 0.15f), sh * 0.38f, sh * 0.045f, l2, 0.95f);
        c.fillGradient(0, Math.round(sh * 0.35f), sw, Math.round(sh * 0.55f), col(l1, 0.25f), col(l1, 0f));
    }

    private void supernova(float pulse) {
        float cx = px(0.5f, 0.2f), cy = sh * 0.3f;
        glowDisc(cx, cy, sh * 0.03f * pulse, 0xFFFFFF, 1f);
        int rays = Math.round(16 * q) + 4;
        for (int i = 0; i < rays; i++) {
            float an = i * 6.2832f / rays + t * 0.1f;
            float len = sh * (0.18f + 0.18f * h(i, 28)) * (0.8f + 0.2f * (float) Math.sin(t * 2 + i));
            line(cx, cy, cx + (float) Math.cos(an) * len, cy + (float) Math.sin(an) * len, 1, i % 2 == 0 ? l1 : l2, 0.55f);
        }
        for (int i = 0; i < 3; i++) {
            float f = (t * 0.2f + i / 3f) % 1f;
            ring(cx, cy, sh * 0.05f + f * sh * 0.5f, i % 2 == 0 ? l2 : l1, (1f - f) * 0.6f);
        }
    }

    private void city() {
        int blocks = 18;
        int base = sh;
        for (int i = 0; i < blocks; i++) {
            int x = i * sw / blocks, w = sw / blocks + 1;
            int hh = Math.round(sh * (0.12f + 0.2f * h(i, 29)));
            c.fill(x, base - hh, x + w, base, col(0x05040E, 0.85f));
            for (int wy = base - hh + 4; wy < base - 4; wy += 9)
                for (int wx = x + 2; wx < x + w - 2; wx += 7)
                    if (h(wx * 7 + wy, 30) > 0.6f) c.fill(wx, wy, wx + 3, wy + 3, col((wx + wy) % 2 == 0 ? l1 : l2, 0.8f));
            c.fill(x, base - hh, x + w, base - hh + 1, col(i % 2 == 0 ? l1 : l2, 0.9f));
        }
        for (int i = 0; i < 2; i++) {
            float sx = sw * (0.25f + 0.5f * i);
            float an = -1.5708f + (float) Math.sin(t * 0.5 + i * 2) * 0.5f;
            line(sx, sh * 0.9f, sx + (float) Math.cos(an) * sh, sh * 0.9f + (float) Math.sin(an) * sh, 3, 0xFFFFFF, 0.12f);
        }
    }

    private void shards() {
        int n = 9;
        float[] xs = new float[n], ys = new float[n];
        for (int i = 0; i < n; i++) { xs[i] = sw * (0.05f + 0.9f * h(i, 31)); ys[i] = sh * (0.05f + 0.7f * h(i, 32)); }
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n, m = (i + 3) % n;
            float pu = 0.5f + 0.5f * (float) Math.sin(t * 0.8 + i);
            line(xs[i], ys[i], xs[j], ys[j], 1, l1, 0.3f + 0.4f * pu);
            line(xs[i], ys[i], xs[m], ys[m], 1, l2, 0.2f + 0.3f * pu);
        }
    }

    private void plasma() {
        float cx = px(0.5f, 0.2f), cy = sh * 0.45f;
        glowDisc(cx, cy, sh * 0.05f, l1, 0.9f);
        int arms = q > 0.7f ? 6 : 4;
        for (int i = 0; i < arms; i++) {
            float an = i * 6.2832f / arms + t * 0.5f;
            float px0 = cx, py0 = cy;
            for (int s2 = 1; s2 <= 6; s2++) {
                float r = sh * 0.05f + s2 * sh * 0.055f;
                float jitter = (h(i * 11 + s2 + (int) (t * 6), 33) - 0.5f) * 0.6f;
                float x = cx + (float) Math.cos(an + jitter) * r, y = cy + (float) Math.sin(an + jitter) * r * 0.8f;
                line(px0, py0, x, y, 3, l2, 0.7f - s2 * 0.08f);
                px0 = x; py0 = y;
            }
        }
    }

    private void kaleido() {
        float cx = sw / 2f, cy = sh * 0.4f;
        int dots = Math.round(24 * q) + 6;
        for (int i = 0; i < dots; i++) {
            float r = sh * 0.05f + h(i, 34) * sh * 0.4f;
            float an = h(i, 35) * 0.785f + t * 0.15f * (0.5f + h(i, 36));
            int color = Argb.lerp(l1, l2, h(i, 37));
            for (int m = 0; m < 8; m++) {
                float a2 = (m % 2 == 0 ? an : -an) + m * 0.785f;
                int x = Math.round(cx + (float) Math.cos(a2) * r), y = Math.round(cy + (float) Math.sin(a2) * r * 0.75f);
                c.fill(x, y, x + 3, y + 3, col(color, 0.6f));
            }
        }
    }

    private void galaxy() {
        float cx = px(0.5f, 0.15f), cy = sh * 0.32f;
        glowDisc(cx, cy, sh * 0.03f, 0xFFF0D8, 0.85f);
        int per = Math.round(60 * q) + 14;
        for (int arm = 0; arm < 2; arm++) {
            for (int i = 0; i < per; i++) {
                float f = i / (float) per;
                float an = f * 5f + arm * 3.1416f + t * 0.05f;
                float r = sh * 0.03f + f * sh * 0.3f;
                float x = cx + (float) Math.cos(an) * r * 1.6f + (h(i + arm * 99, 38) - 0.5f) * 8f;
                float y = cy + (float) Math.sin(an) * r * 0.6f + (h(i + arm * 99, 39) - 0.5f) * 5f;
                c.fill(Math.round(x), Math.round(y), Math.round(x) + 2, Math.round(y) + 2, col(Argb.lerp(l1, l2, f), 0.8f - f * 0.5f));
            }
        }
    }

    private void watercolor() {
        int n = Math.round(3 * q) + 3;
        for (int i = 0; i < n; i++) {
            float x = sw * h(i, 40) + (float) Math.sin(t * 0.1 + i) * sw * 0.04f;
            float y = sh * (0.1f + 0.5f * h(i, 41));
            float r = sh * (0.1f + 0.12f * h(i, 42));
            for (int s2 = 2; s2 >= 1; s2--) disc(x, y, r * (0.55f + 0.3f * s2), (i & 1) == 0 ? l1 : l2, 0.07f);
        }
    }

    private void prism() {
        int n = 5;
        for (int i = 0; i < n; i++) {
            float an = 1.5708f + (float) Math.sin(t * 0.2 + i * 1.3) * 0.5f + (i - 2) * 0.18f;
            int color = Argb.fromHsv((i / (float) n + t * 0.02f) % 1f, 0.6f, 1f);
            float x0 = sw * (0.1f + 0.2f * i);
            for (int w = 0; w < 2; w++)
                line(x0 + w * 6, 0, x0 + w * 6 + (float) Math.cos(an) * sh, (float) Math.sin(an) * sh, 10, color, 0.13f);
        }
    }

    private void beams() {
        int n = Math.round(9 * q) + 3;
        for (int i = 0; i < n; i++) {
            int x = px((i + 0.5f) / n, 0.35f);
            int w = Math.round(sw / (float) n * (0.25f + 0.2f * h(i, 43)));
            float hgt = sh * (0.35f + 0.4f * (0.5f + 0.5f * (float) Math.sin(t * 0.5 + i * 1.9)));
            int color = (i & 1) == 0 ? l1 : l2;
            c.fillGradient(x - w / 2, Math.round(sh - hgt), x + w / 2, sh, col(color, 0f), col(color, 0.28f));
        }
    }

    private void lightning() {
        float cycle = (t * 0.28f) % 1f;
        float f = cycle < 0.04f ? 1f - cycle / 0.04f : (cycle > 0.12f && cycle < 0.15f ? 0.5f : 0f);
        if (f <= 0f) return;
        c.fill(0, 0, sw, sh, col(0xDCE8FF, f * 0.35f));
        int seed = (int) (t * 0.28f);
        float x = sw * (0.2f + 0.6f * h(seed, 44)), y = 0;
        for (int i = 0; i < 9; i++) {
            float nx = x + (h(seed * 13 + i, 45) - 0.5f) * sw * 0.1f, ny = y + sh * 0.07f;
            line(x, y, nx, ny, 2, 0xFFFFFF, f);
            x = nx; y = ny;
        }
    }

    private void weather(SkyPreset.Weather w, float amount) {
        if (w == SkyPreset.Weather.NONE || amount <= 0.01f) return;
        int n = Math.round(90 * amount * q);
        for (int i = 0; i < n; i++) {
            float spd = 0.5f + h(i, 46);
            float ph = (t * 0.45f * spd + h(i, 47)) % 1f;
            float x = sw * h(i, 48), y;
            switch (w) {
                case RAIN -> {
                    y = sh * ph;
                    int xi = Math.round(x + ph * 20);
                    c.fillGradient(xi, Math.round(y), xi + 1, Math.round(y) + 9, col(0xBFD6FF, 0f), col(0xBFD6FF, 0.5f));
                }
                case SNOW -> {
                    y = sh * ph;
                    int xi = Math.round(x + (float) Math.sin(t + i) * 8f);
                    int sz = h(i, 49) > 0.8f ? 3 : 2;
                    c.fill(xi, Math.round(y), xi + sz, Math.round(y) + sz, col(0xFFFFFF, 0.8f));
                }
                case EMBERS -> {
                    y = sh * (1f - ph);
                    int xi = Math.round(x + (float) Math.sin(t * 1.3 + i) * 10f);
                    c.fill(xi, Math.round(y), xi + 2, Math.round(y) + 2, col(Argb.lerp(0xFF7A1A, 0xFFD060, h(i, 50)), (1f - ph) * 0.9f));
                }
                case PETALS -> {
                    y = sh * ph;
                    int xi = Math.round(x + (float) Math.sin(t * 0.8 + i) * 18f);
                    c.fill(xi, Math.round(y), xi + 3, Math.round(y) + 2, col(Argb.lerp(0xFFB7D0, 0xFFFFFF, h(i, 51)), 0.85f));
                }
                default -> { }
            }
        }
    }
}
