package com.tuneflow.client.hud;

import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyModel;
import net.minecraft.client.gui.DrawContext;

/**
 * Screen-space sky effects: parallax stars, soft aurora curtains, an ambient glow and (the 0.1 feature)
 * floating "sky lyrics". Only drawn while the player looks up at open sky, so it never covers normal play.
 * Honest limit: this is a 2D overlay, not a replacement of the game's sky shader, so terrain in front of the
 * sky does not occlude it (it is faint and gated by pitch / sky exposure to keep that unobtrusive).
 */
public final class SkyOverlay {
    private final SkyScene scene = new SkyScene();
    private int lyricIdx = -2;
    private float lyricAnim = 1f;

    public void drawEffects(DrawContext c, int sw, int sh, SkyModel model, SkyModel.State st,
                            float yaw, float pitch, int accent, int secondary, double time, PerfGovernor.Level perf,
                            TuneFlowSettings s) {
        if (st.strength < 0.01f) return;
        scene.draw(c, sw, sh, st.preset, s, st.scene, time, yaw, pitch, st.pulse, accent, secondary,
            perf == PerfGovernor.Level.FULL ? 1f : 0.6f);
        accent = st.light1; secondary = st.light2;
        int acc = Argb.opaque(accent);

        // ambient glow hanging from the top edge
        float amb = st.strength * (0.05f + 0.10f * st.pulse) * (0.4f + 0.6f * st.night);
        int ambA = Math.round(255f * Math.min(0.2f, amb));
        if (ambA > 1) Ui.vGradient(c, 0, 0, sw, Math.round(sh * 0.28f), Argb.withAlpha(acc, ambA), Argb.withAlpha(acc, 0));

        // stars: fixed in sky-space, so they drift as the camera turns
        if (st.starAlpha > 0.01f) {
            int span = Math.max(1, Math.round(sh * 0.7f));
            for (int i = 0; i < st.starCount; i++) {
                int x = Math.floorMod(Math.round(model.starU[i] * sw - yaw * (sw / 90f) * 0.6f), sw);
                int y = Math.floorMod(Math.round(model.starV[i] * span - pitch * 1.1f), span);
                float tw = 0.5f + 0.5f * (float) Math.sin(time * model.starSpeed[i] + model.starPhase[i]);
                int a = Math.round(255f * st.starAlpha * (0.30f + 0.70f * tw));
                if (a < 6) continue;
                int sz = model.starSize[i];
                c.fill(x, y, x + sz, y + sz, Argb.of(a, 232, 240, 255));
            }
        }

        // aurora curtains: each band is a row of vertical gradient strips with a soft horizontal falloff
        int strips = perf.auroraStrips * 2 + 1;
        for (int b = 0; b < st.bandCount; b++) {
            SkyModel.Band band = st.bands[b];
            if (band.alpha < 0.01f) continue;
            float cx = Math.floorMod(Math.round(band.x * sw - yaw * (sw / 90f) * 0.35f), sw);
            float half = band.width * sw / 2f;
            float step = 2f * half / strips;
            for (int k = 0; k < strips; k++) {
                float t = ((k + 0.5f) / strips) * 2f - 1f;
                float fall = (1f - t * t);
                fall *= fall;
                int a = Math.round(255f * band.alpha * fall);
                if (a < 3) continue;
                int x1 = Math.round(cx - half + k * step), x2 = Math.round(cx - half + (k + 1) * step) + 1;
                float wob = (float) Math.sin(time * 0.6 + k * 0.5 + b * 1.3) * sh * 0.02f;
                int y0 = Math.round(sh * 0.02f), ym = Math.round(sh * 0.30f + wob), y1 = Math.round(sh * 0.46f + wob);
                int col = Argb.opaque(band.color);
                Ui.vGradient(c, x1, y0, x2, ym, Argb.withAlpha(col, 0), Argb.withAlpha(col, a));
                Ui.vGradient(c, x1, ym, x2, y1, Argb.withAlpha(col, a), Argb.withAlpha(col, 0));
            }
        }
    }

    /** The current lyric line floating high in the view while looking up (existing 0.1 feature, restyled). */
    public void drawSkyLyrics(DrawContext c, int sw, int sh, SkyModel.State st, Lyrics lyrics, long posMs,
                              TuneFlowSettings s, int accent, float dt) {
        if (!s.skyLyrics || lyrics == null || lyrics.isEmpty() || st.look < 0.05f) return;
        int idx = lyrics.indexAt(posMs);
        if (idx != lyricIdx) { lyricIdx = idx; lyricAnim = s.reducedMotion ? 1f : 0f; }
        lyricAnim = Math.min(1f, lyricAnim + dt / 0.5f * Math.max(0.5f, s.animSpeed));
        float ease = Easing.outCubic(lyricAnim);
        String text = lyrics.textAt(idx);
        if (text.isEmpty()) return;

        int tw = Math.max(1, Ui.textWidth(text));
        float scale = Math.min(1.9f, sw * 0.8f / tw);
        float a = st.look * ease;
        int lit = Argb.mulAlpha(Argb.lerp(0xFFFFFFFF, Argb.opaque(accent), 0.30f), a);
        int soft = Argb.mulAlpha(Argb.opaque(accent), a * 0.28f);

        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(sw / 2f, sh * 0.16f + (1f - ease) * 8f);
        m.scale(scale, scale);
        Ui.text(c, text, -tw / 2 - 1, 0, soft, false);
        Ui.text(c, text, -tw / 2 + 1, 1, soft, false);
        Ui.text(c, text, -tw / 2, 0, lit, true);
        m.popMatrix();

        String next = lyrics.textAt(idx + 1);
        if (!next.isEmpty()) {
            int nw = Ui.textWidth(next);
            float ns = Math.min(1.0f, sw * 0.7f / Math.max(1, nw));
            m.pushMatrix();
            m.translate(sw / 2f, sh * 0.16f + 9f * scale + 6f);
            m.scale(ns, ns);
            Ui.text(c, next, -nw / 2, 0, Argb.mulAlpha(0xFFB8C6D3, a * 0.55f), true);
            m.popMatrix();
        }
    }
}
