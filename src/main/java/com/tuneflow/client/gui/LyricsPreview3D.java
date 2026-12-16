package com.tuneflow.client.gui;

import com.tuneflow.client.render3d.LyricsGlyphs;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.lyrics.LyricsAnim;
import com.tuneflow.core.lyrics.LyricsConfig;
import com.tuneflow.core.lyrics.LyricsProject;
import com.tuneflow.core.lyrics.LyricsScene3D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.OrderedText;
import org.joml.Matrix3x2f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Settings preview of the floating lyrics. It runs the SAME core scene as the game (LyricsScene3D: layout, motion,
 * billboard, depth, distance, fonts via LyricsGlyphs) and projects every line with a perspective camera that swings
 * gently so depth and parallax are visible. The game itself draws through the GPU world pass; the preview has to use the
 * GUI pass, so each line is drawn with the exact projected affine transform of its text plane (first-order exact).
 */
public final class LyricsPreview3D {
    private final LyricsAnim anim = new LyricsAnim();
    private final LyricsScene3D.State st = new LyricsScene3D.State();
    private final com.tuneflow.core.lyrics.LyricsDrift drift = new com.tuneflow.core.lyrics.LyricsDrift();
    private double t;
    private final float[] aff = new float[6];
    public static final float FOV = 36f;      // narrower than the game so the miniature stays readable

    public void reanchor() { st.reanchor(); }

    public void draw(DrawContext c, int sw, int sh, String key, Lyrics ly, long posMs, LyricsConfig cfg, float dt) {
        if (ly == null || ly.isEmpty()) return;
        t += Math.min(0.1f, Math.max(0f, dt));
        int cur = ly.indexAt(posMs);
        anim.update(key, cur, true, dt, cfg);
        float yaw = cfg.previewOrbit ? (float) Math.sin(t * 0.6) * 14f : 0f, pit = cfg.previewOrbit ? (float) Math.sin(t * 0.45) * 3.5f : 0f;
        LyricsScene3D.Cam cam = new LyricsScene3D.Cam(0, 0, 0, yaw, pit);
        float prog = cur >= 0 ? ly.progress(cur, posMs) : 0f;
        List<LyricsScene3D.Item> items;
        if (cfg.render == LyricsConfig.Render.FLYING) { drift.update(cfg, key, cur, cam, anim); items = new ArrayList<>(drift.items(cfg, cam, cur)); }
        else items = new ArrayList<>(LyricsScene3D.build(cfg, st, cam, anim, cur, ly.size(), prog, dt, 7));
        items.sort(Comparator.comparingDouble((LyricsScene3D.Item i) -> -i.dist));
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        var m = c.getMatrices();
        for (LyricsScene3D.Item it : items) {
            String text = ly.textAt(it.line);
            if (text == null || text.isBlank()) continue;
            boolean current = it.current;
            int color = current ? cfg.currentColor : (it.u < 0 ? cfg.prevColor : cfg.nextColor);
            if (cfg.neon && current) color = Argb.lerp(color | 0xFF000000, 0xFFFFFFFF, 0.35f);
            else if (cfg.cinematicHighlight && current) color = Argb.lerp(color | 0xFF000000, cfg.highlightColor | 0xFF000000, 0.25f);
            LyricsGlyphs.Prep p = LyricsGlyphs.prepare(text, cfg, current, color);
            if (p.subs.isEmpty()) continue;
            float k = it.sizeMul * cfg.fontScale;
            float alpha = it.alpha * (current ? cfg.currentOpacity : 1f) * cfg.opacity;
            if (alpha < 0.02f) continue;
            boolean front = LyricsScene3D.facesCamera(it, cam);
            float h = p.height();
            float depthPx = current ? Math.min(cfg.maxLayers, Math.round(cfg.textDepth * 6f)) * 0.8f : 0f;

            if (current && cfg.bgEnabled && cfg.bgStyle != LyricsConfig.BgStyle.NONE) {
                float pad = Math.max(2, cfg.bgPadding);
                float bw = (p.widest + pad * 2f) * cfg.bgScale, bh = (h + pad * 1.6f) * cfg.bgScale;
                float sc = LyricsProject.affine(it, cam, FOV, sw, sh, k, -(depthPx + 1.2f), aff);
                if (sc > 0) {
                    m.pushMatrix(); m.mul(mat(front)); 
                    int base = cfg.bgColor | 0xFF000000;
                    float a = cfg.bgOpacity * alpha;
                    switch (cfg.bgStyle) {
                        case TRANSPARENT -> c.fill(Math.round(-bw / 2), Math.round(-bh / 2), Math.round(bw / 2), Math.round(bh / 2), Argb.withAlpha(base, (int) (255 * a * 0.5f)));
                        case SOFT -> {
                            c.fill(Math.round(-bw / 2 - 4), Math.round(-bh / 2 - 4), Math.round(bw / 2 + 4), Math.round(bh / 2 + 4), Argb.withAlpha(base, (int) (255 * a * 0.25f)));
                            c.fill(Math.round(-bw / 2), Math.round(-bh / 2), Math.round(bw / 2), Math.round(bh / 2), Argb.withAlpha(base, (int) (255 * a * 0.8f)));
                        }
                        case SLAB -> {
                            c.fill(Math.round(-bw / 2), Math.round(-bh / 2), Math.round(bw / 2), Math.round(bh / 2), Argb.withAlpha(Argb.lerp(base, 0xFF000000, 0.35f), (int) (255 * a)));
                            c.fill(Math.round(-bw / 2) + 1, Math.round(-bh / 2) + 1, Math.round(bw / 2) - 1, Math.round(bh / 2) - 1, Argb.withAlpha(base, (int) (255 * a)));
                        }
                        case CINEMATIC -> {
                            c.fill(Math.round(-bw / 2 - 20), Math.round(-bh / 2), Math.round(bw / 2 + 20), Math.round(bh / 2), Argb.withAlpha(base, (int) (255 * a * 0.55f)));
                            int bar = Argb.withAlpha(0xFF000000, (int) (255 * Math.min(1f, a * 1.4f)));
                            c.fill(Math.round(-bw / 2 - 20), Math.round(-bh / 2 - 2), Math.round(bw / 2 + 20), Math.round(-bh / 2), bar);
                            c.fill(Math.round(-bw / 2 - 20), Math.round(bh / 2), Math.round(bw / 2 + 20), Math.round(bh / 2 + 2), bar);
                        }
                        default -> { }
                    }
                    m.popMatrix();
                }
            }

            int litTotal = current && cfg.karaokeHighlight && cfg.animEnabled ? Math.round(prog * p.total) : -1;
            int consumed = 0;
            for (int j = 0; j < p.subs.size(); j++) {
                LyricsGlyphs.Sub s = p.subs.get(j);
                float x0 = com.tuneflow.client.render3d.LyricsGlyphs.alignX(cfg, text, s.w, p.widest), y0 = -h / 2f + j * LyricsGlyphs.LINE_H + 1f;
                int lit = litTotal < 0 ? s.cps.length : Math.max(0, Math.min(s.cps.length, litTotal - consumed));
                consumed += s.cps.length;
                if (current && depthPx > 0.1f && cfg.shadow3d) {
                    int layers = Math.max(1, Math.round(depthPx / 0.8f));
                    for (int l = layers; l >= 1; l--) {
                        float tt = l / (float) layers;
                        int ea = (int) (255 * alpha * cfg.shadowOpacity * (1f - 0.35f * tt));
                        if (LyricsProject.affine(it, cam, FOV, sw, sh, k, -l * 0.8f, aff) > 0) run(c, font, s, x0, y0, lit, ea << 24, cfg.shadowColor, front, false);
                    }
                }
                if (LyricsProject.affine(it, cam, FOV, sw, sh, k, 0f, aff) < 0) continue;
                if (current && (cfg.glow || cfg.neon)) {
                    run(c, font, s, x0 - 0.6f, y0, s.cps.length, Argb.withAlpha(cfg.highlightColor | 0xFF000000, (int) (255 * alpha * (cfg.neon ? 0.55f : 0.35f))), cfg.highlightColor, front, false);
                    run(c, font, s, x0 + 0.6f, y0, s.cps.length, Argb.withAlpha(cfg.highlightColor | 0xFF000000, (int) (255 * alpha * (cfg.neon ? 0.55f : 0.35f))), cfg.highlightColor, front, false);
                }
                if (cfg.outline || cfg.softOutline || cfg.neon) {
                    float oa = cfg.outlineOpacity * (cfg.softOutline && !cfg.outline ? 0.45f : 1f);
                    int oc = Argb.withAlpha((cfg.neon ? cfg.highlightColor : cfg.outlineColor) | 0xFF000000, (int) (255 * alpha * oa));
                    for (int d = 0; d < 4; d++) run(c, font, s, x0 + (d == 0 ? -0.8f : d == 1 ? 0.8f : 0), y0 + (d == 2 ? -0.8f : d == 3 ? 0.8f : 0), s.cps.length, oc, cfg.outlineColor, front, false);
                }
                run(c, font, s, x0, y0, lit, (Math.max(4, (int) (255 * alpha)) << 24) | 0xFFFFFF, -1, front, cfg.shadow && !cfg.shadow3d);
            }
        }
    }

    private Matrix3x2f mat(boolean front) {
        return new Matrix3x2f(front ? aff[0] : -aff[0], front ? aff[1] : -aff[1], aff[2], aff[3], aff[4], aff[5]);
    }

    /** Draws a subline with the transform currently in {@link #aff}. */
    private void run(DrawContext c, TextRenderer font, LyricsGlyphs.Sub s, float x, float y, int lit, int argb, int tint, boolean front, boolean shadow) {
        if ((argb >>> 24) < 4) return;
        var m = c.getMatrices();
        m.pushMatrix();
        m.mul(mat(front));
        if (s.spaced) {
            for (int i = 0; i < s.cps.length; i++) {
                OrderedText g = tint >= 0 ? s.glyph(tint, i) : (i < lit ? s.gLit[i] : s.gDim[i]);
                c.drawText(font, g, Math.round(x + s.xs[i]), Math.round(y), argb, shadow);
            }
        } else {
            OrderedText t = tint >= 0 ? s.solid(tint) : LyricsGlyphs.karaoke(s, lit);
            c.drawText(font, t, Math.round(x), Math.round(y), argb, shadow);
        }
        m.popMatrix();
    }
}
