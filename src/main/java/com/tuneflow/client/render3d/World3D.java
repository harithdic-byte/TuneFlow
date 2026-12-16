package com.tuneflow.client.render3d;

import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.client.fx.WorldFx;
import com.tuneflow.core.fx.FxManager;
import com.tuneflow.core.render3d.CosmeticRig;
import com.tuneflow.core.render3d.Emitter;
import com.tuneflow.core.render3d.KillModels;
import com.tuneflow.core.settings.TuneFlowSettings;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.LightmapTextureManager;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.entity.Entity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LightType;
import net.minecraft.world.World;
import org.joml.Matrix4f;

/**
 * In-world 3D rendering of kill effects and cosmetics. Geometry comes from the pure models in core.render3d and is
 * submitted as real vertices through the world render command queue (drawn together with entities), so it has depth,
 * lighting and perspective like any other object. Effects follow the live victim entity every frame.
 */
public final class World3D {
    private World3D() {}

    private static final Identifier WHITE = Identifier.of("tuneflow", "textures/misc/white.png");
    static final class PlayerPose {
        public double x, y, z;
        public float bodyYaw, headYawRel, headPitch;
        public boolean sneaking;
    }

    private static final FxManager fxm = WorldFx.INSTANCE.manager();
    private static final PlayerPose pose = new PlayerPose();
    private static boolean poseInit;
    private static double lastPoseT;
    private static float smBody, smHead, smPitch;

    private static float wrap(float a) { a %= 360f; if (a > 180f) a -= 360f; if (a < -180f) a += 360f; return a; }

    static PlayerPose playerPose(ClientPlayerEntity p, float tp, double t) {
        Vec3d pos = p.getLerpedPos(tp);
        float dt = (float) Math.min(0.1, Math.max(0.0, t - lastPoseT));
        lastPoseT = t;
        float body = p.getBodyYaw(), head = p.getHeadYaw(), pitch = p.getPitch();
        if (!poseInit) { smBody = body; smHead = head; smPitch = pitch; poseInit = true; }
        float k = 1f - (float) Math.exp(-18.0 * dt);
        smBody += wrap(body - smBody) * k; smHead += wrap(head - smHead) * k; smPitch += (pitch - smPitch) * k;
        pose.x = pos.x; pose.y = pos.y; pose.z = pos.z;
        pose.bodyYaw = smBody;
        pose.headYawRel = Math.max(-60f, Math.min(60f, wrap(smHead - smBody)));
        pose.headPitch = smPitch;
        pose.sneaking = p.isSneaking();
        return pose;
    }

    /** Smoothly following pet position (world space). */
    static double[] petPosition(PlayerPose pp, double t) {
        double by = Math.toRadians(pp.bodyYaw);
        double fx = -Math.sin(by), fz = Math.cos(by), rx = -Math.cos(by), rz = -Math.sin(by);
        double tx = pp.x - fx * 1.1 + rx * 0.9, tz = pp.z - fz * 1.1 + rz * 0.9;
        double ty = pp.y + 1.1 + Math.sin(t * 2.0) * 0.12;
        float dt = (float) Math.min(0.1, Math.max(0.0, t - lastPetT));
        lastPetT = t;
        double dx = tx - petX, dy = ty - petY, dz = tz - petZ;
        if (!petInit || dx * dx + dy * dy + dz * dz > 14 * 14) { petX = tx; petY = ty; petZ = tz; petInit = true; }
        else { float k = 1f - (float) Math.exp(-4.5 * dt); petX += dx * k; petY += dy * k; petZ += dz * k; }
        petOut[0] = petX; petOut[1] = petY; petOut[2] = petZ;
        return petOut;
    }
    private static double lastPetT;
    private static final double[] petOut = new double[3];

    /** Moves every following effect to its victim's current interpolated position (or starts its fade-out if gone). */
    static void trackVictims(World world, float tp, double t) {
        fxm.prune(t, TuneFlowRuntime.settings.killFxSpeed);
        for (FxManager.Instance i : fxm.list()) {
            if (i.entityId < 0) continue;
            Entity en = world.getEntityById(i.entityId);
            boolean present = en != null && !en.isRemoved();
            if (present) { Vec3d p = en.getLerpedPos(tp); fxm.follow(i, true, p.x, p.y, p.z, t); }
            else fxm.follow(i, false, 0, 0, 0, t);
        }
    }

    private static double petX, petY, petZ;
    private static boolean petInit;

    private static int failures;
    private static boolean failedPermanently;

    /** False once the 3D path threw repeatedly; WorldFx then falls back to the old 2D overlay so the mod still works. */
    public static boolean active() { return !failedPermanently; }

    /** True while the 3D sky is in charge (the flat 2D sky layers are then not drawn). */
    public static boolean skyActive() { return !failedPermanently && !Sky3D.failed; }

    public static void register() {
        WorldRenderEvents.BEFORE_ENTITIES.register(World3D::render);
    }

    private static void render(WorldRenderContext ctx) {
        if (failedPermanently) return;
        try {
            draw(ctx);
        } catch (RuntimeException | LinkageError ex) {
            if (++failures >= 3) {
                failedPermanently = true;
                org.slf4j.LoggerFactory.getLogger("TuneFlow").error("3D renderer disabled after repeated errors, using 2D fallback", ex);
            }
        }
    }

    private static void draw(WorldRenderContext ctx) {
        TuneFlowSettings s = TuneFlowRuntime.settings;
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.world == null) return;
        WorldFx fxs = WorldFx.INSTANCE;
        float tp = mc.getRenderTickCounter().getTickProgress(false);
        double now = fxs.clock();
        Vec3d cam = mc.gameRenderer.getCamera().getCameraPos();
        // Coordinates must be camera-relative. If the stack already carries the camera translation, use world coordinates.
        Matrix4f m = ctx.matrices().peek().getPositionMatrix();
        double tx = m.m30(), ty = m.m31(), tz = m.m32();
        boolean stackHasCamera = tx * tx + ty * ty + tz * tz > 0.25;
        double ox = stackHasCamera ? 0 : -cam.x, oy = stackHasCamera ? 0 : -cam.y, oz = stackHasCamera ? 0 : -cam.z;

        Sky3D.draw(ctx, mc, s, now, tp, cam, stackHasCamera);   // sky first, so effects and cosmetics draw over it
        LyricsWorld3D.draw(ctx, mc, cam, ox, oy, oz);            // floating lyrics (own failure counter, never trips the 3D fallback)

        boolean haveFx = !fxs.manager().list().isEmpty();
        boolean haveCos = s.cosmetics && !player.isSpectator() && (!s.cosHead.isEmpty() || !s.cosFace.isEmpty() || !s.cosBack.isEmpty()
            || !s.cosShoulder.isEmpty() || !s.cosPet.isEmpty());
        if (!haveFx && !haveCos) return;

        // ---- kill effects: follow the victim's live position every frame
        if (haveFx) {
            trackVictims(mc.world, tp, now);
            for (FxManager.Instance i : fxs.manager().list()) {
                float vis = i.visibility(now);
                if (vis <= 0f) continue;
                QuadBatch b = new QuadBatch();
                Emitter e = new Emitter(b);
                e.alpha(vis);
                e.translate((float) (i.x + ox), (float) (i.y + oy), (float) (i.z + oz));
                float face = (float) Math.toDegrees(Math.atan2(cam.x - i.x, cam.z - i.z));
                int color = s.killFxCustomColor ? s.killFxColor : i.effect.defaultColor;
                KillModels.build(e, i.effect, (now - i.start) * s.killFxSpeed, color, s.killFxStrength, i.seed, i.height, face);
                b.light = light(mc.world, i.x, i.y + 0.5, i.z);
                submit(ctx, b);
            }
        }

        // ---- cosmetics on the local player (+ the pet in world space)
        if (haveCos) {
            PlayerPose pose = playerPose(player, tp, now);
            QuadBatch b = new QuadBatch();
            Emitter e = new Emitter(b);
            boolean firstPerson = mc.options.getPerspective().isFirstPerson();
            if (!firstPerson) {
                e.push().translate((float) (pose.x + ox), (float) (pose.y + oy), (float) (pose.z + oz)).rotY(-pose.bodyYaw);
                if (pose.sneaking) e.translate(0, -0.12f, 0).rotX(12f);
                CosmeticRig.emitWorn(e, s, pose.headYawRel, pose.headPitch, now, true);
                e.pop();
            }
            b.light = light(mc.world, pose.x, pose.y + 1.0, pose.z);
            submit(ctx, b);
            if (!s.cosPet.isEmpty() && (!firstPerson || s.cosFirstPersonPet)) {
                double[] pp = petPosition(pose, now);
                QuadBatch pb = new QuadBatch();
                Emitter pe = new Emitter(pb);
                float yawToPlayer = (float) Math.toDegrees(Math.atan2(pose.x - pp[0], pose.z - pp[2]));
                pe.push().translate((float) (pp[0] + ox), (float) (pp[1] + oy), (float) (pp[2] + oz)).rotY(yawToPlayer);
                CosmeticRig.emitPet(pe, s, now);
                pe.pop();
                // soft shadow on the ground under the pet
                pe.push().alpha(0.3f).translate((float) (pp[0] + ox), (float) (pose.y + oy + 0.02), (float) (pp[2] + oz));
                pe.box(0, 0, 0, 0.5f * s.cosSize, 0.01f, 0.5f * s.cosSize, 0xFF000000, false);
                pe.pop();
                pb.light = light(mc.world, pp[0], pp[1], pp[2]);
                submit(ctx, pb);
            }
        }
    }

    private static int light(World w, double x, double y, double z) {
        BlockPos p = BlockPos.ofFloored(x, y, z);
        return LightmapTextureManager.pack(w.getLightLevel(LightType.BLOCK, p), w.getLightLevel(LightType.SKY, p));
    }

    static void submit(WorldRenderContext ctx, QuadBatch b) {
        if (b.solid.count > 0) {
            final QuadBatch.Buf buf = b.solid; final int light = b.light;
            RenderLayer layer = RenderLayers.entityTranslucent(WHITE);
            ctx.commandQueue().submitCustom(ctx.matrices(), layer, (entry, vc) -> buf.write(entry, vc, light));
        }
        if (b.glow.count > 0) {
            final QuadBatch.Buf buf = b.glow;
            RenderLayer layer = RenderLayers.entityTranslucentEmissive(WHITE);
            ctx.commandQueue().submitCustom(ctx.matrices(), layer, (entry, vc) -> buf.write(entry, vc, LightmapTextureManager.MAX_LIGHT_COORDINATE));
        }
    }
}
