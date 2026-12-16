package com.tuneflow.client.gui;

import com.tuneflow.core.lyrics.*;
import net.minecraft.client.gui.DrawContext;

import java.util.List;

/** Smoke-test stand-in: runs the real core scene + projection, but draws plain rectangles instead of glyph runs. */
public final class LyricsPreview3D {
    private final LyricsDrift drift = new LyricsDrift();
    private final LyricsAnim anim = new LyricsAnim();
    private final LyricsScene3D.State st = new LyricsScene3D.State();
    public static int lastDrawn;
    public static boolean lastFinite = true;
    public void reanchor() { st.reanchor(); }
    public void draw(DrawContext c, int sw, int sh, String key, Lyrics ly, long posMs, LyricsConfig cfg, float dt) {
        if (ly == null || ly.isEmpty()) return;
        int cur = ly.indexAt(posMs);
        anim.update(key, cur, true, dt, cfg);
        var cam = new LyricsScene3D.Cam(0, 0, 0, 0, 0);
        List<LyricsScene3D.Item> items;
        if (cfg.render == LyricsConfig.Render.FLYING) { drift.update(cfg, key, cur, cam, anim); items = drift.items(cfg, cam, cur); }
        else items = LyricsScene3D.build(cfg, st, cam, anim, cur, ly.size(), ly.progress(Math.max(0, cur), posMs), dt, 7);
        float[] a = new float[6]; lastDrawn = 0;
        for (var it : items) {
            float sc = LyricsProject.affine(it, cam, 36f, sw, sh, it.sizeMul * cfg.fontScale, 0f, a);
            if (sc < 0) continue;
            for (float f : a) if (!Float.isFinite(f)) lastFinite = false;
            c.fill(Math.round(a[4] - 10), Math.round(a[5] - 3), Math.round(a[4] + 10), Math.round(a[5] + 3), 0xFFFFFFFF);
            lastDrawn++;
        }
    }
}
