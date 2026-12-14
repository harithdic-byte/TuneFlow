package com.tuneflow.client.hud;

import com.tuneflow.client.net.CoverLoader;
import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.color.CoverGen;
import com.tuneflow.core.color.Palette;
import com.tuneflow.core.hud.Equalizer;
import com.tuneflow.core.hud.HudController;
import com.tuneflow.core.hud.HudGeometry;
import com.tuneflow.core.hud.Marquee;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.minecraft.client.gui.DrawContext;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * One music card (state + drawing). The live HUD and the settings-screen preview each own an instance,
 * so the preview can run its own demo track and animations without disturbing the real HUD.
 */
public final class HudView {
    private static final int EQ_SLOTS = 10;

    private static final class Cover {
        String key; int res; int[] px; List<CoverGen.Run> runs; Palette palette; boolean fromArt;
    }

    private final HudController controller = new HudController();
    private final Equalizer eq = new Equalizer(EQ_SLOTS);
    private final Map<String, Cover> covers = new LinkedHashMap<>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Cover> e) { return size() > 12; }
    };
    private final Map<String, int[]> art = new ConcurrentHashMap<>();
    private final Set<String> artRequested = ConcurrentHashMap.newKeySet();

    private HudController.Frame frame;
    private double time;
    private float dt;
    private float trackTime;
    private String trackKey = "";
    private int accent = Palette.DEFAULT.accent();
    private int secondary = Palette.DEFAULT.secondary();

    private int lyricIdx = -2;
    private float lyricAnim = 1f;

    public int accent() { return accent; }
    public int secondary() { return secondary; }
    public float beat() { return eq.beat(); }
    public HudController.Frame frame() { return frame; }
    public void poke() { controller.poke(); }

    // ------------------------------------------------------------------ update

    public HudController.Frame tick(float dtSec, TrackSnapshot t, boolean hasLyrics, TuneFlowSettings s,
                                    PerfGovernor.Level perf, boolean force) {
        dt = Math.min(Math.max(dtSec, 0f), 0.25f);
        time += dt;
        eq.update(dt, t != null && t.isPlaying(), time);
        frame = controller.update(dt, t, s, force, hasLyrics);

        TrackSnapshot cur = frame.cur;
        if (cur != null && cur.hasTrack()) {
            Cover c = cover(cur, perf.coverRes);
            int tAcc = s.fixedAccent(c.palette.accent());
            int tSec = s.accentMode == TuneFlowSettings.AccentMode.ALBUM ? c.palette.secondary() : shifted(tAcc);
            float k = 1f - (float) Math.exp(-6f * dt);
            accent = Argb.lerp(accent, tAcc, k);
            secondary = Argb.lerp(secondary, tSec, k);
            if (!cur.key().equals(trackKey)) { trackKey = cur.key(); trackTime = 0f; }
        }
        trackTime += dt;
        return frame;
    }

    private static int shifted(int c) {
        float[] hsv = Argb.toHsv(c);
        return Argb.fromHsv(hsv[0] + 0.10f, Math.max(0.45f, hsv[1]), Math.max(0.85f, hsv[2]));
    }

    private Cover cover(TrackSnapshot t, int res) {
        String key = t.key();
        String ck = key + "#" + res;
        int[] artPx = art.get(key);
        Cover c = covers.get(ck);
        if (c != null && (artPx == null || c.fromArt)) return c;

        if (artPx == null && t.artUrl != null && artRequested.add(key)) {
            CoverLoader.request(t.artUrl, px -> art.put(key, px)); // arrives later; cover rebuilt on the next frame
        }
        c = new Cover();
        c.key = key; c.res = res; c.fromArt = artPx != null;
        c.px = artPx != null ? CoverGen.downsample(artPx, CoverLoader.GRID, CoverLoader.GRID, res) : CoverGen.generate(key, res);
        c.runs = CoverGen.runs(c.px, res);
        c.palette = Palette.fromPixels(c.px);
        covers.put(ck, c);
        return c;
    }

    // ------------------------------------------------------------------ draw

    public void draw(DrawContext ctx, int screenW, int screenH, long posMs, long durMs, Lyrics lyrics,
                     LyricsService.Status lstatus, TuneFlowSettings s, PerfGovernor.Level perf) {
        HudController.Frame f = frame;
        if (f == null || !f.visible || f.cur == null) return;

        HudGeometry g = HudGeometry.compute(s, f.expand);
        float sc = s.hudScale * f.scale;
        float restW = g.w * s.hudScale, restH = g.h * s.hudScale;
        float[] o = HudGeometry.origin(s.anchor, screenW, screenH, restW, restH, s.offsetX, s.offsetY);
        float[] dir = HudGeometry.slideDir(s.anchor);
        float away = 1f - f.slide;
        float x = o[0] + dir[0] * away * (restW + s.offsetX + 12) + (restW - g.w * sc) / 2f;
        float y = o[1] + dir[1] * away * (restH + s.offsetY + 12) + (restH - g.h * sc) / 2f;

        var m = ctx.getMatrices();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(sc, sc);
        try {
            drawCard(ctx, f, g, posMs, durMs, lyrics, lstatus, s, perf);
        } finally {
            m.popMatrix();
        }
    }

    private void drawCard(DrawContext c, HudController.Frame f, HudGeometry g, long posMs, long durMs,
                          Lyrics lyrics, LyricsService.Status lstatus, TuneFlowSettings s, PerfGovernor.Level perf) {
        final int W = Math.round(g.w), H = Math.round(g.h), P = HudGeometry.PAD;
        final float A = Math.max(0f, Math.min(1f, f.alpha * s.hudOpacity));
        final int R = s.cornerRadius;
        final float expand = Math.max(0f, Math.min(1f, f.expand));
        final float beat = eq.beat();
        final int acc = Argb.opaque(accent), sec = Argb.opaque(secondary);

        // ---- background
        if (s.style != TuneFlowSettings.Style.MINIMAL) {
            if (s.glow && perf.glow) Ui.glow(c, 0, 0, W, H, R, acc, A * (0.55f + 0.45f * beat));
            int bg = s.style == TuneFlowSettings.Style.SOLID ? Argb.mulAlpha(0xFF0B1118, A) : Argb.mulAlpha(0xFF101822, 0.86f * A);
            Ui.roundRect(c, 0, 0, W, H, R, bg);
            if (s.style == TuneFlowSettings.Style.GLASS) {
                Ui.vGradient(c, Math.max(R, 1), 1, W - Math.max(R, 1), Math.max(3, H / 2),
                    Argb.mulAlpha(0xFFFFFFFF, 0.07f * A), Argb.mulAlpha(0xFFFFFFFF, 0f));
            }
            Ui.roundBorder(c, 0, 0, W, H, R, Argb.mulAlpha(acc, (s.style == TuneFlowSettings.Style.SOLID ? 0.70f : 0.42f) * A));
        }

        // ---- track block(s) with song transition
        final float songT = f.songT;
        final boolean trans = f.prev != null;
        final boolean calm = s.reducedMotion;
        float ease = Easing.outCubic(songT);
        if (trans) {
            float prevA = 1f - Easing.clamp01(songT * 2.0f);
            float curA = Easing.outCubic(Easing.clamp01((songT - 0.25f) / 0.75f));
            float pdx = 0, cdx = 0, pdy = 0, cdy = 0, pz = 1f, cz = 1f;
            if (!calm) {
                switch (s.songAnim) {
                    case SLIDE -> { pdx = -14f * ease; cdx = 14f * (1f - ease); }
                    case ZOOM -> { pz = 1f + 0.2f * ease; cz = 0.8f + 0.2f * ease; }
                    default -> { pdy = -3f * ease; cdy = 3f * (1f - ease); }
                }
            }
            drawTrack(c, f.prev, g, W, P, A * prevA, pdx, pdy, pz, false, s, perf, acc, sec);
            drawTrack(c, f.cur, g, W, P, A * curA, cdx, cdy, cz, true, s, perf, acc, sec);
        } else {
            drawTrack(c, f.cur, g, W, P, A, 0, 0, 1f, true, s, perf, acc, sec);
        }

        // ---- equalizer (right side of the top row)
        if (s.showEqualizer) {
            int n = perf.eqBars;
            int totalW = n * 3 - 1;
            int ex = W - P - totalW;
            int base = P + (s.showCover ? HudGeometry.COVER / 2 : 11) + 6;
            for (int i = 0; i < n; i++) {
                float v = eq.bar(Math.min(EQ_SLOTS - 1, i * EQ_SLOTS / n));
                int h = Math.max(1, Math.round(v * 14f));
                int col = Argb.mulAlpha(Argb.lerp(acc, sec, n <= 1 ? 0f : i / (float) (n - 1)), 0.95f * A);
                c.fill(ex + i * 3, base - h, ex + i * 3 + 2, base, col);
            }
        }

        // ---- progress + lyrics (fade in as the card expands)
        float eA = A * Easing.smoothstep(0.35f, 0.95f, expand);
        if (eA < 0.02f) return;
        int top = P + (s.showCover ? HudGeometry.COVER : 22) + 5;
        if (s.showProgress) {
            drawProgress(c, P, top, W, posMs, durMs, eA, acc, sec);
            top += 11;
        }
        if (s.showLyrics && !s.lyricsHud) {
            drawLyrics(c, P, top, W, posMs, lyrics, lstatus, s, eA, acc);
        }
    }

    private void drawTrack(DrawContext c, TrackSnapshot t, HudGeometry g, int W, int P, float alpha, float dx, float dy,
                           float coverScale, boolean marquee, TuneFlowSettings s, PerfGovernor.Level perf, int acc, int sec) {
        if (t == null || alpha < 0.02f) return;
        int x0 = P + Math.round(dx), y0 = P + Math.round(dy);
        int textX = x0;
        if (s.showCover) {
            Cover cv = cover(t, perf.coverRes);
            drawCover(c, cv, x0, y0, HudGeometry.COVER, alpha, coverScale, acc);
            textX += HudGeometry.COVER + 7;
        }
        int eqW = s.showEqualizer ? perf.eqBars * 3 - 1 + 8 : 0;
        int boxW = Math.max(20, W - P - textX - eqW + Math.round(dx) * 0);
        int ty = y0 + (s.showCover ? 3 : 1);
        String title = t.displayTitle(), artist = t.displayArtist();
        int titleCol = Argb.mulAlpha(0xFFFFFFFF, alpha), artistCol = Argb.mulAlpha(0xFFB8C6D3, alpha);
        drawClipped(c, title, textX, ty, boxW, titleCol, marquee && !s.reducedMotion);
        drawClipped(c, artist.isEmpty() ? t.sourceLabel() : artist, textX, ty + 11, boxW, artistCol, marquee && !s.reducedMotion);
    }

    private void drawClipped(DrawContext c, String text, int x, int y, int boxW, int color, boolean allowMarquee) {
        int tw = Ui.textWidth(text);
        if (tw <= boxW) { Ui.text(c, text, x, y, color, true); return; }
        if (!allowMarquee) { Ui.text(c, Ui.fit(text, boxW), x, y, color, true); return; }
        float off = Marquee.offset(tw, boxW, trackTime);
        c.enableScissor(x, y - 1, x + boxW, y + Ui.TEXT_H + 1);
        Ui.text(c, text, x + Math.round(off), y, color, true);
        c.disableScissor();
    }

    private void drawCover(DrawContext c, Cover cv, int x, int y, int size, float alpha, float scale, int acc) {
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(x + size / 2f, y + size / 2f);
        m.scale(scale, scale);
        m.translate(-size / 2f, -size / 2f);
        float cell = size / (float) cv.res;
        m.pushMatrix();
        m.scale(cell, cell);
        for (CoverGen.Run r : cv.runs) {
            c.fill(r.x(), r.y(), r.x() + r.w(), r.y() + 1, Argb.mulAlpha(r.color(), alpha));
        }
        m.popMatrix();
        int fc = Argb.mulAlpha(acc, 0.55f * alpha);
        c.fill(-1, -1, size + 1, 0, fc);
        c.fill(-1, size, size + 1, size + 1, fc);
        c.fill(-1, 0, 0, size, fc);
        c.fill(size, 0, size + 1, size, fc);
        m.popMatrix();
    }

    private void drawProgress(DrawContext c, int P, int y, int W, long posMs, long durMs, float alpha, int acc, int sec) {
        String left = fmt(posMs), right = fmt(durMs);
        int tcol = Argb.mulAlpha(0xFFB8C6D3, alpha);
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(P, y + 1);
        m.scale(0.75f, 0.75f);
        Ui.text(c, left, 0, 0, tcol, false);
        m.popMatrix();
        m.pushMatrix();
        m.translate(W - P, y + 1);
        m.scale(0.75f, 0.75f);
        Ui.textRight(c, right, 0, 0, tcol, false);
        m.popMatrix();
        int x0 = P + 22, x1 = W - P - 22, by = y + 3;
        if (x1 <= x0 + 4) return;
        c.fill(x0, by, x1, by + 2, Argb.mulAlpha(0xFFFFFFFF, 0.16f * alpha));
        float frac = durMs <= 0 ? 0f : Easing.clamp01(posMs / (float) durMs);
        int len = Math.round((x1 - x0) * frac);
        if (len > 0) {
            c.fill(x0, by, x0 + len, by + 2, Argb.mulAlpha(acc, alpha));
            c.fill(Math.max(x0, x0 + len - 3), by, x0 + len, by + 2, Argb.mulAlpha(Argb.lerp(acc, sec, 0.6f), alpha));
        }
        c.fill(x0 + len - 1, by - 1, x0 + len + 1, by + 3, Argb.mulAlpha(0xFFFFFFFF, alpha));
    }

    private void drawLyrics(DrawContext c, int P, int top, int W, long posMs, Lyrics lyrics, LyricsService.Status st,
                            TuneFlowSettings s, float alpha, int acc) {
        final int rows = s.lyricRows, RH = HudGeometry.LYRIC_ROW_H;
        final int boxW = W - 2 * P;
        if (lyrics == null || lyrics.isEmpty()) {
            String msg = switch (st) { case LOADING -> "Loading lyrics..."; case NONE -> "No lyrics found"; case UNSYNCED -> "Lyrics not synced"; case OFFLINE -> "Lyrics: offline"; case INSTRUMENTAL -> "Instrumental"; default -> ""; };
            Ui.text(c, msg, P, top + 1, Argb.mulAlpha(0xFF7F8FA0, alpha), false);
            return;
        }
        int idx = lyrics.indexAt(posMs);
        if (idx != lyricIdx) { lyricIdx = idx; lyricAnim = s.reducedMotion ? 1f : 0f; }
        lyricAnim = Math.min(1f, lyricAnim + dt / 0.34f * Math.max(0.5f, s.animSpeed));
        float ease = Easing.outQuint(lyricAnim);

        int slotMin = rows == 3 ? -1 : 0;
        int slotMax = rows == 1 ? 0 : 1;
        float curPos = -slotMin;
        c.enableScissor(P, top, P + boxW, top + rows * RH);
        for (int slot = slotMin - 1; slot <= slotMax + 1; slot++) {
            int li = idx + slot;
            if (li < 0 || li >= lyrics.size()) continue;
            String text = lyrics.textAt(li);
            if (text.isEmpty()) continue;
            float p = (slot - slotMin) + (1f - ease);
            float edge = Math.min(Easing.clamp01(p + 1f), Easing.clamp01(rows - p));
            if (edge <= 0.01f) continue;
            float w = Easing.clamp01(1f - Math.abs(p - curPos));
            float a = alpha * edge * Easing.lerp(0.40f, 1f, w);
            int ty = top + Math.round(p * RH) + 1;
            if (slot == 0) {
                drawKaraoke(c, text, P, ty, boxW, lyrics.progress(idx, posMs), a, acc);
            } else {
                Ui.text(c, Ui.fit(text, boxW), P, ty, Argb.mulAlpha(0xFFE4FAFC, a * 0.85f), false);
            }
        }
        c.disableScissor();
    }

    private void drawKaraoke(DrawContext c, String text, int x, int y, int boxW, float progress, float a, int acc) {
        int tw = Ui.textWidth(text);
        float off = tw > boxW ? -(tw - boxW) * Easing.clamp01(progress * 1.05f) : 0f;
        int tx = x + Math.round(off);
        int dim = Argb.mulAlpha(0xFFB8C6D3, a * 0.75f);
        int lit = Argb.mulAlpha(Argb.lerp(0xFFFFFFFF, acc, 0.30f), a);
        Ui.text(c, text, tx, y, dim, true);
        int edge = tx + Math.round(tw * progress);
        if (edge > tx) {
            c.enableScissor(x, y - 1, Math.min(edge, x + boxW), y + Ui.TEXT_H + 1);
            Ui.text(c, text, tx, y, lit, true);
            c.disableScissor();
        }
    }

    static String fmt(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s / 60) + ":" + String.format("%02d", s % 60);
    }
}
