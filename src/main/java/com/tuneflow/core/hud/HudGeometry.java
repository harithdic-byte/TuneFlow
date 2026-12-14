package com.tuneflow.core.hud;

import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.settings.TuneFlowSettings;

/** Card size + on-screen placement, in GUI pixels. Pure maths. */
public final class HudGeometry {
    public static final int PAD = 6;
    public static final int COVER = 28;
    public static final int COMPACT_W = 172;
    public static final int EXPANDED_W = 214;
    public static final int LYRIC_ROW_H = 11;

    public float w;
    public float h;
    /** Whether the cover is drawn (setting). */
    public boolean cover;
    public float coverSize;

    public static HudGeometry compute(TuneFlowSettings s, float expand) {
        HudGeometry g = new HudGeometry();
        g.cover = s.showCover;
        g.coverSize = s.showCover ? COVER : 0;
        float compactH = PAD * 2 + (s.showCover ? COVER : 22);
        float extra = 0;
        if (s.showProgress) extra += 11;
        if (s.showLyrics && !s.lyricsHud) extra += s.lyricRows * LYRIC_ROW_H + 5;
        float expandedH = compactH + extra;
        float e = Math.max(0f, Math.min(1f, expand));
        g.w = Easing.lerp(COMPACT_W, EXPANDED_W, e) + (expand > 1f ? (expand - 1f) * 6f : 0f);
        g.h = Easing.lerp(compactH, expandedH, expand);
        return g;
    }

    /** Top-left corner of the card for the anchor, before slide offsets. {@code scale} is already applied to w/h. */
    public static float[] origin(TuneFlowSettings.Anchor a, int screenW, int screenH, float scaledW, float scaledH, int ox, int oy) {
        float x, y;
        switch (a) {
            case TOP_LEFT, MIDDLE_LEFT, BOTTOM_LEFT -> x = ox;
            case TOP_RIGHT, MIDDLE_RIGHT, BOTTOM_RIGHT -> x = screenW - scaledW - ox;
            default -> x = (screenW - scaledW) / 2f;
        }
        switch (a) {
            case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> y = oy;
            case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> y = screenH - scaledH - oy;
            default -> y = (screenH - scaledH) / 2f;
        }
        return new float[] { x, y };
    }

    /** Unit direction the card travels from when sliding in (towards the nearest screen edge). */
    public static float[] slideDir(TuneFlowSettings.Anchor a) {
        float dx = 0, dy = 0;
        switch (a) {
            case TOP_LEFT -> { dx = -1; dy = -0.35f; }
            case TOP_CENTER -> dy = -1;
            case TOP_RIGHT -> { dx = 1; dy = -0.35f; }
            case MIDDLE_LEFT -> dx = -1;
            case MIDDLE_RIGHT -> dx = 1;
            case BOTTOM_LEFT -> { dx = -1; dy = 0.35f; }
            case BOTTOM_CENTER -> dy = 1;
            case BOTTOM_RIGHT -> { dx = 1; dy = 0.35f; }
        }
        return new float[] { dx, dy };
    }
}
