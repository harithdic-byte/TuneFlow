package com.tuneflow.client.fx;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.cosmetic.Cosmetics;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.minecraft.client.gui.DrawContext;

/** Draws a cosmetic's pixel art with fills (run-length merged). Used in-world and in the menu preview. */
public final class CosmeticArt {
    private CosmeticArt() {}

    public static int color(Cosmetics.Item it, char ch, TuneFlowSettings s) {
        int idx = ch - 'a';
        if (idx < 0 || idx >= it.palette.length) return 0;
        if (s.cosTint && idx == 0) return Argb.opaque(s.cosColor);
        if (s.cosTint && idx == 1) return Argb.opaque(Argb.lerp(s.cosColor, 0xFF000000, 0.3f));
        return it.palette[idx];
    }

    /**
     * @param cx,cy  screen centre of the sprite (for mirrored wings: the body attachment point)
     * @param cell   pixels per art cell (horizontal scale is cell * xScale, used for the wing flap)
     */
    public static void draw(DrawContext c, Cosmetics.Item it, TuneFlowSettings s, float cx, float cy, float cell,
                            float xScale, float alpha) {
        if (alpha <= 0.01f || cell < 0.4f) return;
        float cw = cell * xScale;
        if (it.mirror) {
            float gap = cell * 0.6f;
            drawGrid(c, it, s, cx + gap, cy - it.rowsN * cell / 2f, cw, cell, false, alpha);
            drawGrid(c, it, s, cx - gap, cy - it.rowsN * cell / 2f, cw, cell, true, alpha);
        } else {
            drawGrid(c, it, s, cx - it.cols * cw / 2f, cy - it.rowsN * cell / 2f, cw, cell, false, alpha);
        }
    }

    private static void drawGrid(DrawContext c, Cosmetics.Item it, TuneFlowSettings s, float x0, float y0,
                                 float cw, float ch, boolean flip, float alpha) {
        for (int r = 0; r < it.rowsN; r++) {
            int y1 = Math.round(y0 + r * ch), y2 = Math.max(y1 + 1, Math.round(y0 + (r + 1) * ch));
            int col = 0;
            while (col < it.cols) {
                char k = it.at(col, r);
                if (k == '.') { col++; continue; }
                int end = col + 1;
                while (end < it.cols && it.at(end, r) == k) end++;
                float a = flip ? x0 - end * cw : x0 + col * cw;
                float b = flip ? x0 - col * cw : x0 + end * cw;
                int x1 = Math.round(a), x2 = Math.max(x1 + 1, Math.round(b));
                c.fill(x1, y1, x2, y2, Argb.mulAlpha(color(it, k, s), alpha));
                col = end;
            }
        }
    }
}
