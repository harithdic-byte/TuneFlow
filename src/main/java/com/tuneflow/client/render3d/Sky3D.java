package com.tuneflow.client.render3d;

import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.render3d.Emitter;
import com.tuneflow.core.sky.SkyModel;
import com.tuneflow.core.sky.SkyPreset;
import com.tuneflow.core.sky3d.SkyCtx;
import com.tuneflow.core.sky3d.SkyCtxBuilder;
import com.tuneflow.core.sky3d.SkyScene3D;
import com.tuneflow.core.sky3d.SkyScenes;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 3D Sky Renderer. Every sky preset is real geometry in the world (see core/sky3d): it is built each frame around a sky
 * ANCHOR that follows the camera only after it moved more than a few blocks, so nearer layers shift against farther ones
 * when the player walks (true parallax) while the sky never runs away. It is drawn from the world render event, so it
 * stays after the menu closes and needs no screen or HUD. Detail follows the quality setting / performance governor and
 * only ever removes geometry; it never falls back to a flat picture (the old 2D sky is used only if this code crashes).
 */
final class Sky3D {
    private Sky3D() {}

    private static final SkyCtx CTX = new SkyCtx();
    private static final double[] ANCHOR = new double[3];
    private static boolean anchored;
    private static float vis;
    private static double lastT;
    private static int failures;
    static volatile boolean failed;

    static boolean enabled(TuneFlowSettings s) { return !failed && s.skyEffects; }

    static void draw(net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext ctx, MinecraftClient mc, TuneFlowSettings s,
                     double now, float tp, Vec3d cam, boolean stackHasCamera) {
        try {
            if (mc.world == null || mc.world.getRegistryKey() != World.OVERWORLD) { vis = 0; anchored = false; return; }
            float dt = (float) Math.min(0.1, Math.max(0.0, now - lastT));
            lastT = now;
            SkyPreset p = SkyPreset.byId(s.skyPreset);
            PerfGovernor.Level lv = TuneFlowRuntime.PERF.level(s.perfMode);
            int perfQ = lv == PerfGovernor.Level.FULL ? 2 : lv == PerfGovernor.Level.REDUCED ? 1 : 0;
            boolean wanted = enabled(s) && (s.skyAlways || TuneFlowRuntime.TRACK.get().hasTrack());
            float night = SkyModel.night(mc.world.getTimeOfDay());
            float target = SkyCtxBuilder.fill(CTX, s, p, TuneFlowRuntime.LIVE.accent(), TuneFlowRuntime.LIVE.secondary(), TuneFlowRuntime.LIVE.beat(),
                now, night, mc.world.getRainGradient(tp), mc.options.getClampedViewDistance() * 16f, perfQ);
            if (!wanted) target = 0f;
            vis += (target - vis) * (1f - (float) Math.exp(-3.0 * dt));
            if (vis < 0.012f) return;

            Camera camera = mc.gameRenderer.getCamera();
            double yr = Math.toRadians(camera.getYaw()), pr = Math.toRadians(camera.getPitch());
            CTX.fx = (float) (-Math.sin(yr) * Math.cos(pr)); CTX.fy = (float) -Math.sin(pr); CTX.fz = (float) (Math.cos(yr) * Math.cos(pr));
            CTX.cullCos = (float) Math.cos(1.45);                 // generous: wide FOV / aspect, objects add their own size
            CTX.vis = 1f;                                         // fading is done once, by the emitter alpha below

            if (!anchored || Math.abs(cam.x - ANCHOR[0]) + Math.abs(cam.z - ANCHOR[2]) > 400) { ANCHOR[0] = cam.x; ANCHOR[1] = cam.y; ANCHOR[2] = cam.z; anchored = true; }
            SkyCtxBuilder.follow(ANCHOR, cam.x, cam.y, cam.z, CTX.R * 0.07);
            CTX.camX = (float) (cam.x - ANCHOR[0]); CTX.camY = (float) (cam.y - ANCHOR[1]); CTX.camZ = (float) (cam.z - ANCHOR[2]);

            double bx = stackHasCamera ? ANCHOR[0] : ANCHOR[0] - cam.x, by = stackHasCamera ? ANCHOR[1] : ANCHOR[1] - cam.y, bz = stackHasCamera ? ANCHOR[2] : ANCHOR[2] - cam.z;
            QuadBatch b = new QuadBatch();
            Emitter e = new Emitter(b);
            e.translate((float) bx, (float) by, (float) bz);
            e.alpha(vis);
            SkyScene3D scene = SkyScenes.forPreset(p);
            scene.build(e, CTX);
            World3D.submit(ctx, b);
            failures = 0;
        } catch (RuntimeException | LinkageError ex) {
            if (++failures >= 3) {
                failed = true;
                org.slf4j.LoggerFactory.getLogger("TuneFlow").error("3D sky disabled after repeated errors, using the 2D sky", ex);
            }
        }
    }
}
