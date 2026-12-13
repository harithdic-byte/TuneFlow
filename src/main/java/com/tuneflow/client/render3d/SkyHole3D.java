package com.tuneflow.client.render3d;

import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.render3d.BlackHoleModel;
import com.tuneflow.core.render3d.Emitter;
import com.tuneflow.core.render3d.StarDome;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyModel;
import com.tuneflow.core.sky.SkyPreset;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Camera;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * The black-hole sky as real geometry in the world: a horizon sphere, a tilted accretion disk with Doppler beaming,
 * a lensed halo, jets, infalling particles and a lensed star field. It lives at a FIXED world direction (so it stays in
 * place when you turn), is re-anchored to the camera every frame (so it never gets closer, like a sky object) and is
 * rendered from the world render event, so it does not depend on any screen or HUD being open.
 */
final class SkyHole3D {
    private SkyHole3D() {}

    static final float AZ_DEG = 35f, EL_DEG = 26f;
    private static float vis;
    private static double lastT;
    private static int failures;
    static volatile boolean failed;

    static boolean enabled(TuneFlowSettings s) {
        return !failed && s.skyEffects && SkyPreset.byId(s.skyPreset).id.equals("black_hole");
    }

    static void draw(net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext ctx, MinecraftClient mc, TuneFlowSettings s,
                     double now, float tp, Vec3d cam, boolean stackHasCamera) {
        try {
            if (mc.world == null || mc.world.getRegistryKey() != World.OVERWORLD) { vis = 0; return; }
            float dt = (float) Math.min(0.1, Math.max(0.0, now - lastT));
            lastT = now;
            float night = SkyModel.night(mc.world.getTimeOfDay());
            float rain = mc.world.getRainGradient(tp);
            float base = 0.35f + 0.65f * s.skyStrength;
            float dayF = s.skyDay ? 1f : 0.06f + 0.94f * night;
            float target = enabled(s) ? base * dayF * (1f - 0.8f * rain) : 0f;
            vis += (target - vis) * (1f - (float) Math.exp(-3.0 * dt));
            if (vis < 0.012f) return;

            double az = Math.toRadians(AZ_DEG), el = Math.toRadians(EL_DEG);
            float dx = (float) (-Math.sin(az) * Math.cos(el)), dy = (float) Math.sin(el), dz = (float) (Math.cos(az) * Math.cos(el));

            // skip the work when the hole is far outside the view
            Camera camera = mc.gameRenderer.getCamera();
            double yr = Math.toRadians(camera.getYaw()), pr = Math.toRadians(camera.getPitch());
            double fx = -Math.sin(yr) * Math.cos(pr), fy = -Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
            boolean inView = fx * dx + fy * dy + fz * dz > 0.03;

            float view = mc.options.getClampedViewDistance() * 16f;
            float dist = Math.max(24f, Math.min(110f, view * 0.42f));
            float rs = dist * 0.065f;
            PerfGovernor.Level lv = TuneFlowRuntime.PERF.level(s.perfMode);
            int quality = lv == PerfGovernor.Level.FULL ? 2 : lv == PerfGovernor.Level.REDUCED ? 1 : 0;

            double bx = stackHasCamera ? cam.x : 0, by = stackHasCamera ? cam.y : 0, bz = stackHasCamera ? cam.z : 0;
            QuadBatch b = new QuadBatch();
            Emitter e = new Emitter(b);
            e.translate((float) bx, (float) by, (float) bz);

            // star field with the lens applied (world-fixed directions around the camera)
            float shadow = rs / dist;
            int stars = quality == 2 ? 360 : quality == 1 ? 200 : 90;
            StarDome.build(e, stars, now * s.skySpeed, vis, dx, dy, dz, dist * 1.02f, dist * 0.0026f, shadow, shadow * 1.15f);

            if (inView) {
                float vx = -dx, vy = -dy, vz = -dz;                    // hole -> camera
                float yaw = (float) Math.toDegrees(Math.atan2(vx, vz));
                float pitch = (float) Math.toDegrees(Math.asin(-vy));
                e.push().translate(dx * dist, dy * dist, dz * dist).rotY(yaw).rotX(pitch).scale(rs);
                BlackHoleModel.build(e, now * s.skySpeed, quality, vis, 0xFF000000 | SkyPreset.byId(s.skyPreset).light1, 0xFF000000 | SkyPreset.byId(s.skyPreset).light2);
                e.pop();
            }
            World3D.submit(ctx, b);
            failures = 0;
        } catch (RuntimeException | LinkageError ex) {
            if (++failures >= 3) {
                failed = true;
                org.slf4j.LoggerFactory.getLogger("TuneFlow").error("3D black-hole sky disabled after repeated errors, using the 2D sky", ex);
            }
        }
    }
}
