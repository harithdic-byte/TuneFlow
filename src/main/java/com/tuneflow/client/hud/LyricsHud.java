package com.tuneflow.client.hud;

import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.text.BidiText;
import net.minecraft.client.gui.DrawContext;

import java.util.List;

/**
 * The standalone lyrics HUD: previous / current / next line with sliding, scaling and fading transitions and a
 * karaoke wipe on the current line (right-to-left for Arabic). Independent of the song card and of the companion:
 * it only needs lyrics + a playback position. Lines are drawn through {@link Ui}, which shapes Arabic.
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
     * @param posMs    playback position with the user's lyric offset already applied
     */
    public void draw(DrawContext c, int sw, int sh, String trackKey, LyricsService.State st, long posMs,
                     TuneFlowSettings s, int accent, float dtIn) {
        float dt = Math.min(0.1f, Math.max(0f, dtIn));
        boolean has = s.lyricsHud && trackKey != null && !trackKey.isEmpty();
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

        boolean synced = status == LyricsService.Status.READY && !st.synced().isEmpty();
        boolean plain = status == LyricsService.Status.UNSYNCED && !st.plain().isEmpty();
        boolean chip = !synced && !plain && has && (statusAge < 4.5f) && !(status == LyricsService.Status.LOADING && statusAge < 0.8f)
            && status != LyricsService.Status.IDLE;
        float target = (synced || plain || chip) ? 1f : 0f;
        vis = Easing.damp(vis, target, 9f, dt);
        if (vis < 0.01f) return;

        final float base = s.lyricsOpacity * vis;
        final int x = Math.round(sw * s.lyricsX);
        final int y = Math.round(sh * s.lyricsY);
        final float sc = s.lyricsScale;
        final float maxW = sw * 0.84f;

        if (synced) {
            drawSynced(c, x, y, sc, maxW, st.synced(), posMs, s, accent, base, dt);
        } else if (plain) {
            drawPlain(c, x, y, sc, maxW, st.plain(), base, accent);
        } else if (chip) {
            String msg = switch (status) {
                case LOADING -> "Loading lyrics...";
                case NONE -> "No lyrics found for this song";
                case OFFLINE -> "Lyrics unavailable (no internet) - retrying";
                case INSTRUMENTAL -> "Instrumental";
                default -> "";
            };
            float a = base * Easing.clamp01((4.5f - statusAge) / 0.7f);
            drawLine(c, msg, x, y, Math.max(0.8f, sc * 0.7f), maxW, 0xFFB8C6D3, a, false, false, 0f, accent);
        }
    }

    private void drawSynced(DrawContext c, int x, int y, float sc, float maxW, Lyrics ly, long posMs,
                            TuneFlowSettings s, int accent, float base, float dt) {
        int now = ly.indexAt(posMs);
        if (now != idx) {
            // first reading after a track change just appears; later changes slide
            boolean first = idx == -2;
            idx = now;
            anim = (first || s.reducedMotion) ? 1f : 0f;
        }
        anim = Math.min(1f, anim + dt / 0.38f * Math.max(0.5f, s.animSpeed));
        float ease = Easing.outQuint(anim);
        final float step = 9f * sc + 6f;
        final int lo = -1, hi = s.lyricsNext ? 2 : 0;

        if (s.lyricsBackdrop) {
            int w = 0;
            for (int slot = Math.min(0, lo + 1); slot <= Math.min(1, hi); slot++) {
                String t = ly.textAt(now + slot);
                w = Math.max(w, Math.round(Math.min(maxW, Ui.textWidth(t) * sc * (slot == 0 ? 1f : 0.75f))));
            }
            if (w > 0) {
                int bh = Math.round(step * (s.lyricsNext ? 3.1f : 1.5f));
                int bw = w + Math.round(26 * sc);
                Ui.roundRect(c, x - bw / 2, y - Math.round(step * (s.lyricsNext ? 1.05f : 0.75f)), bw, bh, 5,
                    Argb.withAlpha(0xFF05080E, Math.round(110 * base)));
            }
        }
        for (int slot = lo; slot <= hi; slot++) {
            String text = ly.textAt(now + slot);
            if (text.isEmpty()) continue;
            float p = slot + (1f - ease);                       // line position, sliding up as the song moves on
            float w = Easing.clamp01(1f - Math.abs(p));         // 1 = the active line
            float edge = Easing.clamp01(2.2f - Math.abs(p > 0 ? p - 0.2f : p * 1.6f));
            float a = base * edge * Easing.lerp(0.34f, 1f, w);
            if (a < 0.02f) continue;
            float k = Easing.lerp(0.70f, 1f, w) * sc;
            int ly0 = y + Math.round(p * step);
            boolean main = slot == 0;
            float prog = main ? ly.progress(now, posMs) : 0f;
            drawLine(c, text, x, ly0, k, maxW, main ? 0xFFFFFFFF : 0xFFC9D6E2, a, main, main, prog, accent);
        }
    }

    private void drawPlain(DrawContext c, int x, int y, float sc, float maxW, List<String> lines, float base, int accent) {
        float step = 9f * sc + 6f;
        drawLine(c, "Lyrics found - not synced", x, y - Math.round(step * 0.9f), Math.max(0.8f, sc * 0.6f), maxW, 0xFF8FA3B5, base * 0.85f, false, false, 0f, accent);
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            drawLine(c, lines.get(i), x, y + Math.round(i * step * 0.85f), sc * 0.85f, maxW, 0xFFE4EEF6, base * (i == 0 ? 0.95f : 0.7f), false, false, 0f, accent);
        }
    }

    /** One centred line at (cx, cy), scaled so it fits maxW (never below 60% - then it is ellipsised). */
    private void drawLine(DrawContext c, String text, int cx, int cy, float k, float maxW, int color, float a,
                          boolean glow, boolean karaoke, float progress, int accent) {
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
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(cx, cy);
        m.scale(fit, fit);
        int x0 = -tw / 2, y0 = -Ui.TEXT_H / 2;
        int lit = Argb.mulAlpha(Argb.lerp(color, Argb.opaque(accent), karaoke ? 0.30f : 0.10f), a);
        if (glow) {
            int soft = Argb.mulAlpha(Argb.opaque(accent), a * 0.30f);
            Ui.text(c, text, x0 - 1, y0, soft, false);
            Ui.text(c, text, x0 + 1, y0 + 1, soft, false);
        }
        if (karaoke) {
            // dim base, then the sung part lit; Arabic is sung right to left so the wipe starts at the right edge
            Ui.text(c, text, x0, y0, Argb.mulAlpha(0xFFAAB8C6, a * 0.72f), true);
            int cut = Math.round(tw * progress);
            if (cut > 0) {
                int l = rtl ? x0 + tw - cut : x0, r = rtl ? x0 + tw : x0 + cut;
                c.enableScissor(l, y0 - 2, r, y0 + Ui.TEXT_H + 2);
                Ui.text(c, text, x0, y0, lit, true);
                c.disableScissor();
            }
        } else {
            Ui.text(c, text, x0, y0, lit, true);
        }
        m.popMatrix();
    }
}
