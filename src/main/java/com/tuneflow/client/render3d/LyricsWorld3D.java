package com.tuneflow.client.render3d;

import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.lyrics.LyricsAnim;
import com.tuneflow.core.lyrics.LyricsConfig;
import com.tuneflow.core.lyrics.LyricsScene3D;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.List;

/**
 * The floating lyrics, drawn as real objects in the world. Every line is an item of the core {@link LyricsScene3D}
 * (world position + orientation + scale computed from the game camera); this class only applies that transform to the
 * matrix stack of the world render pass and submits the text through the world render command queue, exactly like
 * vanilla draws name tags and sign text. Nothing here uses DrawContext / the HUD.
 *
 * No network, no file access and no font loading happen here: lyrics arrive through {@link #feed}, prepared glyph runs
 * are cached in {@link LyricsGlyphs}. If the renderer throws 3 times it switches itself off and the 2D HUD takes over.
 */
public final class LyricsWorld3D {
    private LyricsWorld3D() {}

    private static final Identifier WHITE = Identifier.of("tuneflow", "textures/misc/white.png");
    private static final int FULL_LIGHT = LightmapTextureManager.MAX_LIGHT_COORDINATE;

    public static volatile boolean failed;
    private static int failures;

    private record Feed(boolean visible, String key, Lyrics lyrics, long posMs, boolean playing, long atNanos) {}
    private static volatile Feed feed = new Feed(false, "", Lyrics.EMPTY, 0, false, 0);

    private static final LyricsAnim ANIM = new LyricsAnim();
    private static final com.tuneflow.core.lyrics.LyricsDrift DRIFT = new com.tuneflow.core.lyrics.LyricsDrift();
    private static final LyricsScene3D.State STATE = new LyricsScene3D.State();
    private static long lastNanos;
    private static int lastWorld, lastWorld2;
    /** Diagnostics for /tuneflow diag. */
    public static volatile int lastItems, lastSubmits;
    public static volatile String lastError = "";

    /** Called once per HUD frame by the runtime with the true playback position. */
    public static void feed(boolean visible, String key, Lyrics ly, long posMs, boolean playing) {
        feed = new Feed(visible, key == null ? "" : key, ly == null ? Lyrics.EMPTY : ly, posMs, playing, System.nanoTime());
    }

    /** True when the world renderer is responsible for these lyrics (the 2D HUD then stays quiet). */
    public static boolean owns(LyricsConfig c, LyricsService.State st) {
        return c.render != LyricsConfig.Render.HUD_2D && !failed && World3D.active()
            && st != null && st.status() == LyricsService.Status.READY && st.synced() != null && !st.synced().isEmpty();
    }

    public static void reset() { DRIFT.clear(); ANIM.update("", -1, false, 0, new LyricsConfig()); STATE.reanchor(); LyricsGlyphs.clear(); }
    public static void reanchor() { STATE.reanchor(); }

    /** Entry from the world render pass (already inside World3D's guarded draw). */
    static void draw(WorldRenderContext ctx, MinecraftClient mc, Vec3d camPos, double ox, double oy, double oz) {
        if (failed) return;
        try {
            drawInner(ctx, mc, camPos, ox, oy, oz);
        } catch (RuntimeException | LinkageError ex) {
            lastError = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            if (++failures >= 3) {
                failed = true;
                org.slf4j.LoggerFactory.getLogger("TuneFlow").error("3D lyrics disabled after repeated errors, using the 2D lyrics HUD", ex);
            }
        }
    }

    private static void drawInner(WorldRenderContext ctx, MinecraftClient mc, Vec3d camPos, double ox, double oy, double oz) {
        LyricsConfig c = com.tuneflow.client.TuneFlowRuntime.lyrics;
        Feed f = feed;
        long now = System.nanoTime();
        double dt = lastNanos == 0 ? 0 : Math.min(0.25, (now - lastNanos) / 1e9);
        lastNanos = now;
        lastItems = 0; lastSubmits = 0;
        if (c.render == LyricsConfig.Render.HUD_2D || !f.visible || f.lyrics.isEmpty()) {
            ANIM.update(f.key, -1, false, dt, c);       // keeps the track key current so a song change always resets
            return;
        }
        if (now - f.atNanos > 400_000_000L) return;                // HUD not ticking (screen closed etc.)
        if (c.hideWithHud && mc.options.hudHidden) return;

        // true playback position: the HUD feed plus the time since it was fed
        long pos = f.posMs + (f.playing ? (now - f.atNanos) / 1_000_000L : 0);
        if (c.syncMode == LyricsConfig.SyncMode.ANTICIPATE) pos += c.leadMs;
        int cur = f.lyrics.indexAt(pos);
        ANIM.update(f.key, cur, f.playing, dt, c);
        float prog = cur >= 0 ? f.lyrics.progress(cur, pos) : 0f;

        var camera = mc.gameRenderer.getCamera();
        LyricsScene3D.Cam cam = new LyricsScene3D.Cam(camPos.x, camPos.y, camPos.z, camera.getYaw(), camera.getPitch());
        int worldKey = System.identityHashCode(mc.world);
        if (worldKey != lastWorld) { lastWorld = worldKey; STATE.reanchor(); }
        List<LyricsScene3D.Item> items;
        if (c.render == LyricsConfig.Render.FLYING) {
            if (worldKey != lastWorld2) { lastWorld2 = worldKey; DRIFT.clear(); }
            DRIFT.update(c, f.key, cur, cam, ANIM);
            items = DRIFT.items(c, cam, cur);
        } else {
            items = LyricsScene3D.build(c, STATE, cam, ANIM, cur, f.lyrics.size(), prog, dt, worldKey);
        }
        lastItems = items.size();
        if (items.isEmpty()) return;

        TextRenderer font = mc.textRenderer;
        MatrixStack ms = ctx.matrices();
        net.minecraft.client.font.TextRenderer.TextLayerType tl = c.throughWalls
            ? TextRenderer.TextLayerType.SEE_THROUGH : TextRenderer.TextLayerType.NORMAL;
        for (LyricsScene3D.Item it : items) {
            String text = f.lyrics.textAt(it.line);
            if (text == null || text.isBlank()) continue;
            boolean current = it.current;
            int color = current ? c.currentColor : (it.u < 0 ? c.prevColor : c.nextColor);
            if (c.neon && current) color = Argb.lerp(color | 0xFF000000, 0xFFFFFFFF, 0.35f);
            else if (c.cinematicHighlight && current) color = Argb.lerp(color | 0xFF000000, c.highlightColor | 0xFF000000, 0.25f);
            LyricsGlyphs.Prep p = LyricsGlyphs.prepare(text, c, current, color);
            if (p.subs.isEmpty()) continue;

            float k = it.sizeMul * c.fontScale;
            float[] m = it.m.clone();
            // readable from both sides for FIXED_WORLD text: turn the plane around when its back faces the camera
            if (!LyricsScene3D.facesCamera(it, cam)) { m[0] = -m[0]; m[1] = -m[1]; m[2] = -m[2]; m[6] = -m[6]; m[7] = -m[7]; m[8] = -m[8]; }
            Matrix4f mat = new Matrix4f(m[0] * k, m[1] * k, m[2] * k, 0, m[3] * k, m[4] * k, m[5] * k, 0, m[6] * k, m[7] * k, m[8] * k, 0,
                (float) (m[9] + ox), (float) (m[10] + oy), (float) (m[11] + oz), 1f);
            float alpha = it.alpha * (current ? c.currentOpacity : 1f) * c.opacity;
            if (alpha < 0.02f) continue;
            ms.push();
            ms.multiplyPositionMatrix(mat);
            float h = p.height();
            int qLayers = c.quality == LyricsConfig.Quality.LOW ? 0 : c.quality == LyricsConfig.Quality.MEDIUM ? 2 : c.maxLayers;
            float depthPx = current ? Math.min(qLayers, Math.round(c.textDepth * 6f)) * 0.8f : 0f;
            boolean fx = c.quality != LyricsConfig.Quality.LOW;

            if (current && c.bgEnabled && c.bgStyle != LyricsConfig.BgStyle.NONE) backdrop(ctx, ms, c, p, h, depthPx, (float) ANIM.time, alpha);

            int litTotal = current && c.karaokeHighlight && c.animEnabled ? Math.round(prog * p.total) : -1;
            int consumed = 0;
            for (int j = 0; j < p.subs.size(); j++) {
                LyricsGlyphs.Sub s = p.subs.get(j);
                float x0 = alignX(c, text, s.w, p.widest), y0 = -h / 2f + j * LyricsGlyphs.LINE_H + 1f;
                int lit = litTotal < 0 ? s.cps.length : Math.max(0, Math.min(s.cps.length, litTotal - consumed));
                consumed += s.cps.length;
                // 1) extrusion: stacked darker copies behind the text give the letters real thickness
                if (current && depthPx > 0.1f && c.shadow3d) {
                    int layers = Math.max(1, Math.round(depthPx / 0.8f));
                    for (int l = layers; l >= 1; l--) {
                        float t = l / (float) layers;
                        int ea = (int) (255 * alpha * c.shadowOpacity * (1f - 0.35f * t));
                        ms.push();
                        ms.translate(0, 0, -l * 0.8f);
                        submitRun(ctx, ms, s, x0, y0, lit, false, ea << 24, c.shadowColor, tl, 0);
                        ms.pop();
                        lastSubmits++;
                    }
                }
                // 2) glow: one wider, tinted copy behind the glyphs
                if (current && fx && (c.glow || c.neon)) {
                    ms.push(); ms.translate(0, 0, -0.4f);
                    int gc = Argb.withAlpha(c.highlightColor | 0xFF000000, (int) (255 * alpha * (c.neon ? 0.55f : 0.35f)));
                    submitRun(ctx, ms, s, x0, y0, s.cps.length, false, gc, c.highlightColor, tl, gc);
                    ms.pop(); lastSubmits++;
                }
                // 3) the text itself
                int aa = Math.max(4, (int) (255 * alpha));
                int outline = 0;
                if (c.outline || c.softOutline || c.neon) {
                    float oa = c.outlineOpacity * (c.softOutline && !c.outline ? 0.45f : 1f);
                    outline = Argb.withAlpha((c.neon ? c.highlightColor : c.outlineColor) | 0xFF000000, (int) (255 * alpha * oa));
                    if ((outline >>> 24) < 4) outline = 0;
                }
                submitRun(ctx, ms, s, x0, y0, lit, c.shadow && !c.shadow3d, (aa << 24) | 0xFFFFFF, -1, tl, outline);
                lastSubmits++;
            }
            ms.pop();
        }
    }

    private static float alignX(LyricsConfig c, String text, float w, float widest) {
        LyricsConfig.Align a = com.tuneflow.core.text.BidiText.isRtl(text) ? c.alignArabic : c.alignEnglish;
        return switch (a) { case LEFT -> -widest / 2f; case RIGHT -> widest / 2f - w; default -> -w / 2f; };
    }

    /** One wrapped subline. `lit` = characters already sung (karaoke). tint >= 0 draws it in that single RGB colour. */
    private static void submitRun(WorldRenderContext ctx, MatrixStack ms, LyricsGlyphs.Sub s, float x, float y, int lit, boolean shadow, int argb, int tint,
                                  TextRenderer.TextLayerType layer, int outline) {
        if ((argb >>> 24) < 4) return;                       // vanilla treats alpha < 4 as opaque
        var q = ctx.commandQueue();
        if (s.spaced) {
            for (int i = 0; i < s.cps.length; i++) {
                OrderedText g = tint >= 0 ? s.glyph(tint, i) : (i < lit ? s.gLit[i] : s.gDim[i]);
                q.submitText(ms, x + s.xs[i], y, g, shadow, layer, FULL_LIGHT, argb, 0, outline);
            }
        } else {
            OrderedText t = tint >= 0 ? s.solid(tint) : LyricsGlyphs.karaoke(s, lit);
            q.submitText(ms, x, y, t, shadow, layer, FULL_LIGHT, argb, 0, outline);
        }
    }

    // ------------------------------------------------------------------------------------------ backdrop
    private static void backdrop(WorldRenderContext ctx, MatrixStack ms, LyricsConfig c, LyricsGlyphs.Prep p, float h, float depthPx, float time, float alpha) {
        float pad = Math.max(2, c.bgPadding);
        float breathe = c.bgAnimate ? 1f + 0.03f * (float) Math.sin(time * 1.6) : 1f;
        float w = (p.widest + pad * 2f) * c.bgScale * breathe, hh = (h + pad * 1.6f) * c.bgScale * breathe;
        float z = -(depthPx + 1.2f);
        float dz = c.bgDepth / Math.max(0.0001f, com.tuneflow.core.lyrics.LyricsScene3D.PX);   // slab thickness in text px
        int base = c.bgColor | 0xFF000000;
        float a = c.bgOpacity * alpha;
        float rotY = (float) Math.toRadians(c.bgRotation + (c.bgAnimate ? 4f * Math.sin(time * 0.8) : 0f));
        final float cs = (float) Math.cos(rotY), sn = (float) Math.sin(rotY);
        RenderLayer layer = RenderLayers.entityTranslucent(WHITE);
        LyricsConfig.BgStyle st = c.bgStyle;
        ctx.commandQueue().submitCustom(ms, layer, (entry, vc) -> {
            switch (st) {
                case TRANSPARENT -> quad(entry, vc, -w / 2, -hh / 2, w / 2, hh / 2, z, cs, sn, Argb.withAlpha(base, (int) (255 * a * 0.5f)));
                case SOFT -> {
                    quad(entry, vc, -w / 2 - 4, -hh / 2 - 4, w / 2 + 4, hh / 2 + 4, z - 0.1f, cs, sn, Argb.withAlpha(base, (int) (255 * a * 0.25f)));
                    quad(entry, vc, -w / 2 - 2, -hh / 2 - 2, w / 2 + 2, hh / 2 + 2, z - 0.05f, cs, sn, Argb.withAlpha(base, (int) (255 * a * 0.45f)));
                    quad(entry, vc, -w / 2, -hh / 2, w / 2, hh / 2, z, cs, sn, Argb.withAlpha(base, (int) (255 * a * 0.8f)));
                }
                case SLAB -> {   // a real box: front, back and four sides
                    float zf = z, zb = z - Math.max(1f, dz);
                    int front = Argb.withAlpha(base, (int) (255 * a)), side = Argb.withAlpha(Argb.lerp(base, 0xFF000000, 0.35f), (int) (255 * a));
                    quad(entry, vc, -w / 2, -hh / 2, w / 2, hh / 2, zf, cs, sn, front);
                    quad(entry, vc, -w / 2, -hh / 2, w / 2, hh / 2, zb, cs, sn, side);
                    sideQ(entry, vc, -w / 2, -hh / 2, -w / 2, hh / 2, zf, zb, cs, sn, side);
                    sideQ(entry, vc, w / 2, -hh / 2, w / 2, hh / 2, zf, zb, cs, sn, side);
                    sideQ(entry, vc, -w / 2, -hh / 2, w / 2, -hh / 2, zf, zb, cs, sn, side);
                    sideQ(entry, vc, -w / 2, hh / 2, w / 2, hh / 2, zf, zb, cs, sn, side);
                }
                case CINEMATIC -> {   // soft dark band + two thin letterbox bars
                    quad(entry, vc, -w / 2 - 20, -hh / 2, w / 2 + 20, hh / 2, z, cs, sn, Argb.withAlpha(base, (int) (255 * a * 0.55f)));
                    int bar = Argb.withAlpha(0xFF000000, (int) (255 * Math.min(1f, a * 1.4f)));
                    quad(entry, vc, -w / 2 - 20, -hh / 2 - 2, w / 2 + 20, -hh / 2, z + 0.05f, cs, sn, bar);
                    quad(entry, vc, -w / 2 - 20, hh / 2, w / 2 + 20, hh / 2 + 2, z + 0.05f, cs, sn, bar);
                }
                default -> { }
            }
        });
        lastSubmits++;
    }

    private static void quad(MatrixStack.Entry e, net.minecraft.client.render.VertexConsumer vc, float x1, float y1, float x2, float y2, float z, float cs, float sn, int argb) {
        if ((argb >>> 24) < 2) return;
        v(e, vc, x1, y1, z, cs, sn, argb); v(e, vc, x1, y2, z, cs, sn, argb); v(e, vc, x2, y2, z, cs, sn, argb); v(e, vc, x2, y1, z, cs, sn, argb);
        v(e, vc, x2, y1, z, cs, sn, argb); v(e, vc, x2, y2, z, cs, sn, argb); v(e, vc, x1, y2, z, cs, sn, argb); v(e, vc, x1, y1, z, cs, sn, argb);   // back side too
    }

    private static void sideQ(MatrixStack.Entry e, net.minecraft.client.render.VertexConsumer vc, float x1, float y1, float x2, float y2, float zf, float zb, float cs, float sn, int argb) {
        v(e, vc, x1, y1, zf, cs, sn, argb); v(e, vc, x2, y2, zf, cs, sn, argb); v(e, vc, x2, y2, zb, cs, sn, argb); v(e, vc, x1, y1, zb, cs, sn, argb);
        v(e, vc, x1, y1, zb, cs, sn, argb); v(e, vc, x2, y2, zb, cs, sn, argb); v(e, vc, x2, y2, zf, cs, sn, argb); v(e, vc, x1, y1, zf, cs, sn, argb);
    }

    private static void v(MatrixStack.Entry e, net.minecraft.client.render.VertexConsumer vc, float x, float y, float z, float cs, float sn, int argb) {
        float rx = x * cs + z * sn, rz = -x * sn + z * cs;      // yaw of the backdrop around its own centre
        vc.vertex(e, rx, y, rz).color(argb).texture(0.5f, 0.5f).overlay(OverlayTexture.DEFAULT_UV).light(FULL_LIGHT).normal(e, 0f, 0f, 1f);
    }
}
