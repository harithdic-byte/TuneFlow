package com.tuneflow.client.world;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.Vec3d;

/**
 * The only place (with KillTracker) that touches live world / camera state. Kept tiny so the rest of the
 * effect code stays pure. Camera = first-person eye, or a simple 4-block orbit for third person.
 */
public final class WorldBridge {
    private WorldBridge() {}

    public static final class View {
        public double cx, cy, cz;       // camera position
        public float yaw, pitch, fov;   // camera orientation (degrees) + vertical fov
        public double px, py, pz;       // player feet position (interpolated)
        public float bodyYaw;
        public boolean firstPerson, front;
    }

    private static final double THIRD_PERSON_DISTANCE = 4.0;

    public static boolean view(View v, float tickProgress) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        if (p == null || mc.world == null) return false;
        Vec3d pos = p.getLerpedPos(tickProgress);
        double eye = p.getEyeY() - p.getY();
        v.px = pos.x; v.py = pos.y; v.pz = pos.z;
        v.bodyYaw = p.getBodyYaw();
        v.fov = mc.options.getFov().getValue();
        var persp = mc.options.getPerspective();
        v.firstPerson = persp.isFirstPerson();
        v.front = persp.isFrontView();
        float yaw = p.getYaw(), pitch = p.getPitch();
        double cx = pos.x, cy = pos.y + eye, cz = pos.z;
        if (!v.firstPerson) {
            double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
            double fx = -Math.sin(yr) * Math.cos(pr), fy = -Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
            double sgn = v.front ? 1 : -1; // back view: behind the head; front view: in front, looking back
            cx += fx * THIRD_PERSON_DISTANCE * sgn; cy += fy * THIRD_PERSON_DISTANCE * sgn; cz += fz * THIRD_PERSON_DISTANCE * sgn;
            if (v.front) { yaw += 180f; pitch = -pitch; }
        }
        v.cx = cx; v.cy = cy; v.cz = cz; v.yaw = yaw; v.pitch = pitch;
        return true;
    }

    /** A point about 4 blocks in front of the player, at body height (used by "play in world" previews). */
    public static boolean previewPoint(double[] out) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity p = mc.player;
        if (p == null) return false;
        double yr = Math.toRadians(p.getYaw());
        out[0] = p.getX() - Math.sin(yr) * 4.0;
        out[1] = p.getY() + 0.9;
        out[2] = p.getZ() + Math.cos(yr) * 4.0;
        return true;
    }
}
