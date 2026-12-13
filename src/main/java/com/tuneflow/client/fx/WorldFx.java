package com.tuneflow.client.fx;

import com.tuneflow.client.world.WorldBridge;
import com.tuneflow.core.cosmetic.Cosmetics;
import com.tuneflow.core.fx.FxManager;
import com.tuneflow.core.fx.KillEffect;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.world.Projector;
import net.minecraft.client.gui.DrawContext;

/** Per-frame orchestration of kill effects and in-world cosmetics (projected onto the HUD layer). */
public final class WorldFx implements KillListener {
    public static final WorldFx INSTANCE = new WorldFx();

    private final FxManager fx = new FxManager();
    private final KillFxScene scene = new KillFxScene();
    private final WorldBridge.View view = new WorldBridge.View();
    private final float[] pr = new float[4];
    private int counter;
    private double petX, petY, petZ;
    private boolean petInit;
    private double pendingAt = -1;
    private double now;

    public static volatile float tickProgress = 1f;

    private WorldFx() {}

    public FxManager manager() { return fx; }

    /** Keeps the effect clock running even while a screen is open (so scheduled previews fire on time). */
    public void tickClock(double nowSec) { /* own wall clock is used, see clock() */ }

    private static final long T0 = System.nanoTime();
    /** Seconds since start; independent of the HUD, so effects keep running when the HUD is hidden (F1). */
    public double clock() { return (System.nanoTime() - T0) / 1e9; }

    // ------------------------------------------------------------------ 3D support (used by render3d.World3D)

    // ------------------------------------------------------------------ kills

    @Override
    public void onKill(int entityId, double x, double y, double z, float height, boolean player) {
        TuneFlowSettings s = com.tuneflow.client.TuneFlowRuntime.settings;
        if (!s.killFx) return;
        if (s.killFxTargets == TuneFlowSettings.KillTargets.PLAYERS && !player) return;
        KillEffect e = pick(s);
        fx.spawnFollowing(e, entityId, x, y, z, height, clock(), counter * 977 + e.ordinal() * 131 + (int) (clock() * 100));
    }

    private KillEffect pick(TuneFlowSettings s) {
        if (KillEffect.isRandom(s.killFxId)) return KillEffect.values()[Math.floorMod(++counter * 7 + (int) (clock() * 13), KillEffect.values().length)];
        return KillEffect.byId(s.killFxId);
    }

    public void spawn(KillEffect e, double x, double y, double z, float height) {
        fx.spawn(e, x, y, z, height, clock(), counter * 977 + e.ordinal() * 131 + (int) (clock() * 100));
    }

    /** Called from the menu: plays the chosen effect in the world, in front of the player, after the menu closed. */
    public void schedulePreview(double delaySec) { pendingAt = clock() + delaySec; }

    // ------------------------------------------------------------------ frame

    public void render(DrawContext c, int sw, int sh, double nowSec, float dt, TuneFlowSettings s, PerfGovernor.Level perf) {
        if (com.tuneflow.client.render3d.World3D.active()) {
            // 3D path draws everything; here we only run the preview scheduler and pruning.
            double t = clock();
            if (pendingAt > 0 && t >= pendingAt) {
                pendingAt = -1;
                double[] pt = new double[3];
                if (WorldBridge.previewPoint(pt)) spawn(pick(s), pt[0], pt[1] - 0.9, pt[2], 1.8f);
            }
            fx.prune(t, s.killFxSpeed);
            return;
        }
        nowSec = clock();
        this.now = nowSec;
        float speed = s.killFxSpeed;
        fx.prune(nowSec, speed);
        if (pendingAt > 0 && nowSec >= pendingAt) {
            pendingAt = -1;
            double[] pt = new double[3];
            if (WorldBridge.previewPoint(pt)) spawn(pickPreview(s), pt[0], pt[1] - 0.9, pt[2], 1.8f);
        }
        boolean haveFx = !fx.list().isEmpty();
        boolean haveCos = s.cosmetics && (!s.cosHead.isEmpty() || !s.cosFace.isEmpty() || !s.cosBack.isEmpty()
            || !s.cosShoulder.isEmpty() || !s.cosPet.isEmpty());
        if (!haveFx && !haveCos) return;
        if (!WorldBridge.view(view, tickProgress)) return;
        float q = perf == PerfGovernor.Level.FULL ? 1f : (perf == PerfGovernor.Level.REDUCED ? 0.7f : 0.45f);

        if (haveFx) {
            for (FxManager.Instance i : fx.list()) {
                if (!Projector.project(view.cx, view.cy, view.cz, view.yaw, view.pitch, view.fov, sw, sh,
                    i.x, i.y + i.height / 2, i.z, pr)) continue;
                int color = s.killFxCustomColor ? s.killFxColor : i.effect.defaultColor;
                scene.draw(c, i.effect, sw, sh, pr[0], pr[1], pr[2], i.progress(nowSec, speed), color, s.killFxStrength, i.seed, q);
            }
        }
        if (haveCos) drawCosmetics(c, sw, sh, s, dt);
    }

    private KillEffect pickPreview(TuneFlowSettings s) { return pick(s); }

    // ------------------------------------------------------------------ cosmetics

    private void drawCosmetics(DrawContext c, int sw, int sh, TuneFlowSettings s, float dt) {
        double by = Math.toRadians(view.bodyYaw);
        double fx = -Math.sin(by), fz = Math.cos(by);       // body forward
        double rx = -Math.cos(by), rz = -Math.sin(by);      // body right
        if (!view.firstPerson) {
            drawItem(c, sw, sh, s, Cosmetics.byId(s.cosHead), fx, fz, rx, rz);
            if (view.front) drawItem(c, sw, sh, s, Cosmetics.byId(s.cosFace), fx, fz, rx, rz);
            if (!view.front) drawItem(c, sw, sh, s, Cosmetics.byId(s.cosBack), fx, fz, rx, rz);
            drawItem(c, sw, sh, s, Cosmetics.byId(s.cosShoulder), fx, fz, rx, rz);
        }
        Cosmetics.Item pet = Cosmetics.byId(s.cosPet);
        if (pet != null && pet.slot == Cosmetics.Slot.PET && (!view.firstPerson || s.cosFirstPersonPet)) drawPet(c, sw, sh, s, pet, fx, fz, rx, rz, dt);
        else petInit = false;
    }

    private void drawItem(DrawContext c, int sw, int sh, TuneFlowSettings s, Cosmetics.Item it,
                          double fx, double fz, double rx, double rz) {
        if (it == null) return;
        double bob = it.anim == Cosmetics.Anim.BOB ? Math.sin(now * 2.4) * 0.04 : 0;
        double wx = view.px + rx * it.right + fx * it.forward;
        double wz = view.pz + rz * it.right + fz * it.forward;
        double wy = view.py + it.up + bob;
        if (!Projector.project(view.cx, view.cy, view.cz, view.yaw, view.pitch, view.fov, sw, sh, wx, wy, wz, pr)) return;
        float cell = it.width * s.cosSize * pr[2] / it.cols;
        float xs = 1f;
        float alpha = 1f;
        if (it.anim == Cosmetics.Anim.FLAP) xs = 0.55f + 0.45f * (float) Math.abs(Math.cos(now * 2.2));
        if (it.anim == Cosmetics.Anim.FLICKER) alpha = 0.75f + 0.25f * (float) Math.sin(now * 17);
        CosmeticArt.draw(c, it, s, pr[0], pr[1], cell, xs, alpha);
    }

    private void drawPet(DrawContext c, int sw, int sh, TuneFlowSettings s, Cosmetics.Item it,
                         double fx, double fz, double rx, double rz, float dt) {
        double tx = view.px - fx * 1.1 + rx * 0.9;
        double tz = view.pz - fz * 1.1 + rz * 0.9;
        double ty = view.py + 1.1 + Math.sin(now * 2.0) * 0.12;
        double dx = tx - petX, dy = ty - petY, dz = tz - petZ;
        if (!petInit || dx * dx + dy * dy + dz * dz > 14 * 14) { petX = tx; petY = ty; petZ = tz; petInit = true; }
        else {
            float k = 1f - (float) Math.exp(-4.5 * Math.min(0.1f, dt));
            petX += dx * k; petY += dy * k; petZ += dz * k;
        }
        if (!Projector.project(view.cx, view.cy, view.cz, view.yaw, view.pitch, view.fov, sw, sh, petX, petY, petZ, pr)) return;
        float cell = it.width * s.cosSize * pr[2] / it.cols;
        float alpha = it.anim == Cosmetics.Anim.FLICKER ? 0.8f + 0.2f * (float) Math.sin(now * 13) : 1f;
        // soft shadow blob under the pet so it reads as "in the world"
        if (Projector.project(view.cx, view.cy, view.cz, view.yaw, view.pitch, view.fov, sw, sh, petX, view.py + 0.02, petZ, pr)) {
            float r = it.width * s.cosSize * pr[2] * 0.45f;
            c.fill(Math.round(pr[0] - r), Math.round(pr[1] - 1), Math.round(pr[0] + r), Math.round(pr[1] + 1), 0x40000000);
        }
        Projector.project(view.cx, view.cy, view.cz, view.yaw, view.pitch, view.fov, sw, sh, petX, petY, petZ, pr);
        CosmeticArt.draw(c, it, s, pr[0], pr[1], cell, 1f, alpha);
    }

}
