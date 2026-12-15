package com.tuneflow.client.hud;

import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.lyrics.LyricsConfig;
import com.tuneflow.core.lyrics.LyricsLayout;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.text.BidiText;
import net.minecraft.client.gui.DrawContext;

import java.util.List;

/**
 * The standalone lyrics HUD. Everything about how it looks comes from {@link LyricsConfig} (its own settings file);
 * it only needs lyrics + a playback position, so it is independent of the song card and of the companion link.
 * The same code draws the in-game HUD and the live preview in the Lyrics panel.
 * Timing is per LINE: LRCLIB has no word timestamps, so the karaoke wipe is an interpolation across the line, not word sync.
 */
public final class LyricsHud {
    private String key = "";
    private int idx = -2;
    private float anim = 1f;
    private float vis = 0f;
    private float statusAge = 0f;
    private LyricsService.Status lastStatus = LyricsService.Status.IDLE;

    /**
     * @param trackKey key of the track that is playing now (lyrics of any other key are ignored)
     * @param posMs    playback position with the user's sync offset already applied
     */
    public void draw(DrawContext c, int sw, int sh, String trackKey, LyricsService.State st, long posMs,
                     LyricsConfig cfg, TuneFlowSettings s, int accent, float dtIn) {
        float dt = Math.min(0.1f, Math.max(0f, dtIn));
        boolean has = cfg.enabled && trackKey != null && !trackKey.isEmpty();
        // A previous song's lyrics must never show: the state has to belong to the track that is playing.
        boolean mine = has && trackKey.equals(st.key());
        LyricsService.Status status = mine ? st.status() : (has ? LyricsService.Status.LOADING : LyricsService.Status.IDLE);
        if (!trackKey.equals(key) || status != lastStatus) {
            if (!trackKey.equals(key)) { idx = -2; anim = 1f; }
            key = trackKey == null ? "" : trackKey;
            lastStatus = status;
            statusAge = 0f;
        }
        statusAge += dt;

        boolean synced = status == LyricsService.Status.READY && !st.synced().isEmpty() && cfg.showCurrent;
        boolean plain = status == LyricsService.Status.UNSYNCED && !st.plain().isEmpty() && cfg.allowPlain;
        boolean chip = cfg.showStatus && !synced && !plain && has && (statusAge < 4.5f)
            && !(status == LyricsService.Status.LOADING && statusAge < 0.8f) && status != LyricsService.Status.IDLE
            && !(status == LyricsService.Status.UNSYNCED && !cfg.allowPlain);
        float target = (synced || plain || chip) ? 1f : 0f;
        float ms = target > vis ? cfg.fadeInMs : cfg.fadeOutMs;
        vis = ms <= 1f || !cfg.animEnabled ? target : (target > vis ? Math.min(target, vis + dt * 1000f / ms) : Math.max(target, vis - dt * 1000f / ms));
        if (vis < 0.01f) return;
        final float base = cfg.opacity * vis;

        if (synced) drawSynced(c, sw, sh, st.synced(), posMs, cfg, s, accent, base, dt);
        else if (plain) drawPlain(c, sw, sh, st.plain(), cfg, base, accent);
        else if (chip) {
            String msg = switch (status) {
                case LOADING -> "Loading lyrics...";
                case NONE -> "No lyrics found for this song";
                case OFFLINE -> "Lyrics unavailable (no internet) - retrying";
                case INSTRUMENTAL -> "Instrumental";
                default -> "";
            };
            float a = base * Easing.clamp01((4.5f - statusAge) / 0.7f);
            LyricsLayout.Place p = LyricsLayout.clamp(LyricsLayout.base(cfg, sw, sh), sw, sh, 8, 8, Math.round(sw * cfg.width / 2));
            drawLine(c, msg, p.cx(), p.cy(), Math.max(0.8f, cfg.size * 0.7f), sw * cfg.width, sw * cfg.width / 2f, LyricsConfig.Align.CENTER, 0xFFB8C6D3, a, cfg, false, false, 0f, accent);
        }
    }

    private void drawSynced(DrawContext c, int sw, int sh, Lyrics ly, long posMs, LyricsConfig cfg, TuneFlowSettings s,
                            int accent, float base, float dt) {
        int now = ly.indexAt(posMs);
        boolean instant = !cfg.animEnabled || s.reducedMotion || cfg.anim == LyricsConfig.Anim.MINIMAL;
        if (now != idx) {
            boolean first = idx == -2;     // first reading after a track change just appears
            idx = now;
            anim = (first || instant) ? 1f : 0f;
        }
        anim = Math.min(1f, anim + dt / 0.38f * cfg.animSpeed);
        final float ease = Easing.outQuint(anim);
        final boolean moves = cfg.anim == LyricsConfig.Anim.KARAOKE || cfg.anim == LyricsConfig.Anim.SLIDE;
        final float move = moves ? cfg.animStrength : 0f;
        final float maxW = sw * cfg.width;
        final float step = (9f * cfg.size + 6f) * cfg.lineSpacing;
        final int lo = -cfg.prevLines, hi = cfg.nextLines;

        // block extent (needed for the backdrop and to keep it clear of the hotbar)
        float widest = 0;
        for (int slot = lo; slot <= hi; slot++) {
            String t = ly.textAt(now + slot);
            if (t.isEmpty()) continue;
            float k = cfg.size * (slot == 0 ? cfg.currentSize : (slot < 0 ? cfg.prevSize : cfg.nextSize));
            widest = Math.max(widest, Math.min(maxW, Ui.textWidth(t) * k));
        }
        if (widest <= 0) return;
        int pad = cfg.bgPadding;
        int above = Math.round(-lo * step + 5f * cfg.size) + pad, below = Math.round(hi * step + 5f * cfg.size) + pad + cfg.bgHeightExtra;
        float boxW = cfg.bgWidth > 0 ? sw * cfg.bgWidth : widest;
        int half = Math.round(Math.max(boxW, widest) / 2f) + pad;
        LyricsLayout.Place p = LyricsLayout.clamp(LyricsLayout.base(cfg, sw, sh), sw, sh, above, below, half);
        final int cx = p.cx(), cy = p.cy();

        if (cfg.bgEnabled && cfg.bgOpacity > 0.01f) {
            int bw = Math.round(cfg.bgWidth > 0 ? sw * cfg.bgWidth : widest + 2 * pad), bh = above + below;
            int bx = cx - bw / 2;
            int r = switch (cfg.bgCorner) { case SQUARE -> 0; case ROUNDED -> 5; case PILL -> Math.min(bh / 2, 14); };
            int by = cy - above;
            Ui.roundRect(c, bx, by, bw, bh, r, Argb.withAlpha(cfg.bgColor | 0xFF000000, Math.round(255 * cfg.bgOpacity * base)));
            if (cfg.border) Ui.roundBorder(c, bx, by, bw, bh, r, Argb.withAlpha(cfg.borderColor | 0xFF000000, Math.round(140 * base)));
        }
        for (int slot = lo; slot <= hi; slot++) {
            String text = ly.textAt(now + slot);
            if (text.isEmpty()) continue;
            float p0 = slot + (1f - ease) * move;                 // line position, sliding up as the song moves on
            float w = Easing.clamp01(1f - Math.abs(p0));          // 1 = the active line
            boolean before = p0 < 0;
            float groupSize = before ? cfg.prevSize : cfg.nextSize;
            float groupOp = before ? cfg.prevOpacity : cfg.nextOpacity;
            int groupCol = before ? cfg.prevColor : cfg.nextColor;
            float fade = before ? cfg.prevFade : cfg.nextFade;
            int dist = Math.max(0, Math.abs(slot) - 1);
            float falloff = (float) Math.pow(1f - 0.42f * fade, dist);
            float edge = Easing.clamp01(2.2f - Math.abs(p0 > 0 ? p0 - 0.2f : p0 * 1.6f));
            float a = base * edge * Easing.lerp(groupOp * falloff, cfg.currentOpacity, w);
            if (cfg.anim == LyricsConfig.Anim.FADE && slot == 0) a *= Easing.lerp(0.25f, 1f, ease);
            if (a < 0.02f) continue;
            float k = cfg.size * Easing.lerp(groupSize, cfg.currentSize, w);
            if (cfg.anim == LyricsConfig.Anim.POP && slot == 0) k *= Easing.lerp(1f - 0.18f * cfg.animStrength, 1f, Easing.outBack(anim));
            int col = Argb.lerp(groupCol, cfg.currentColor, w);
            boolean main = slot == 0;
            boolean karaoke = main && cfg.anim == LyricsConfig.Anim.KARAOKE && cfg.animEnabled;
            float prog = karaoke ? ly.progress(now, posMs) : 0f;
            drawLine(c, text, cx, cy + Math.round(p0 * step), k, maxW, Math.max(boxW, widest) / 2f, cfg.align, col, a, cfg, main && cfg.boldCurrent, karaoke, prog, accent);
        }
    }

    private void drawPlain(DrawContext c, int sw, int sh, List<String> lines, LyricsConfig cfg, float base, int accent) {
        float step = (9f * cfg.size + 6f) * cfg.lineSpacing;
        int shown = Math.min(2, lines.size());
        int half = Math.round(sw * cfg.width / 2f);
        LyricsLayout.Place p = LyricsLayout.clamp(LyricsLayout.base(cfg, sw, sh), sw, sh, Math.round(step * 1.2f), Math.round(step * shown), half);
        float maxW = sw * cfg.width;
        drawLine(c, "Lyrics found - not synced", p.cx(), p.cy() - Math.round(step * 0.9f), Math.max(0.8f, cfg.size * 0.6f), maxW, maxW / 2f, cfg.align, 0xFF8FA3B5, base * 0.85f, cfg, false, false, 0f, accent);
        for (int i = 0; i < shown; i++) {
            drawLine(c, lines.get(i), p.cx(), p.cy() + Math.round(i * step * 0.85f), cfg.size * 0.85f, maxW, maxW / 2f, cfg.align, cfg.currentColor, base * (i == 0 ? 0.95f : 0.7f), cfg, false, false, 0f, accent);
        }
    }

    /** One line anchored at (cx, cy) per the alignment, scaled so it fits maxW (never below 60% - then it is ellipsised). */
    private void drawLine(DrawContext c, String text, int cx, int cy, float k, float maxW, float anchorHalf, LyricsConfig.Align align, int color, float a,
                          LyricsConfig cfg, boolean bold, boolean karaoke, float progress, int accent) {
        if (text == null || text.isEmpty() || a < 0.02f) return;
        int tw = Ui.textWidth(text);
        if (tw <= 0) return;
        float fit = tw * k > maxW ? maxW / tw : k;
        if (fit < k * 0.6f) {
            fit = k * 0.6f;
            text = Ui.fit(text, Math.round(maxW / fit));
            tw = Ui.textWidth(text);
        }
        boolean rtl = BidiText.isRtl(text);
        int ax = switch (align) { case LEFT -> cx - Math.round(anchorHalf); case RIGHT -> cx + Math.round(anchorHalf); default -> cx; };
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(ax, cy);
        m.scale(fit, fit);
        int x0 = switch (align) { case LEFT -> 0; case RIGHT -> -tw; default -> -tw / 2; };
        int y0 = -Ui.TEXT_H / 2;
        int lit = Argb.mulAlpha(color | 0xFF000000, a);
        int sh = Argb.mulAlpha(cfg.shadowColor | 0xFF000000, a * 0.85f);
        if (karaoke && cfg.highlight > 0.01f) {
            int soft = Argb.mulAlpha(cfg.highlightColor | 0xFF000000, a * 0.30f * cfg.highlight);
            Ui.text(c, text, x0 - 1, y0, soft, false);
            Ui.text(c, text, x0 + 1, y0 + 1, soft, false);
        }
        if (cfg.outline) {
            Ui.text(c, text, x0 - 1, y0, sh, false); Ui.text(c, text, x0 + 1, y0, sh, false);
            Ui.text(c, text, x0, y0 - 1, sh, false); Ui.text(c, text, x0, y0 + 1, sh, false);
        } else if (cfg.shadow) {
            Ui.text(c, text, x0 + 1, y0 + 1, sh, false);
        }
        if (karaoke) {
            // dim base, then the sung part lit; Arabic is sung right to left so the wipe starts at the right edge
            int dim = Argb.mulAlpha(Argb.lerp(color | 0xFF000000, 0xFF8A97A6, 0.45f), a * 0.72f);
            Ui.text(c, text, x0, y0, dim, false);
            if (bold) Ui.text(c, text, x0 + 1, y0, dim, false);
            int cut = Math.round(tw * progress);
            if (cut > 0) {
                int l = rtl ? x0 + tw - cut : x0, r = rtl ? x0 + tw : x0 + cut;
                c.enableScissor(l, y0 - 2, r, y0 + Ui.TEXT_H + 2);
                Ui.text(c, text, x0, y0, lit, false);
                if (bold) Ui.text(c, text, x0 + 1, y0, lit, false);
                c.disableScissor();
            }
        } else {
            Ui.text(c, text, x0, y0, lit, false);
            if (bold) Ui.text(c, text, x0 + 1, y0, lit, false);
        }
        m.popMatrix();
    }
}
