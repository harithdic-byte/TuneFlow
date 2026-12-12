package com.tuneflow.core.world;

/**
 * Projects world points onto the (GUI-scaled) screen with a plain pinhole camera, so 2D effects can be
 * anchored to real positions. Minecraft convention: yaw 0 looks towards +Z, positive pitch looks down,
 * fov is the vertical field of view in degrees. Approximation: ignores view-bobbing and hand sway.
 */
public final class Projector {
    private Projector() {}

    /** Result: out[0]=x, out[1]=y (GUI px), out[2]=pixels per block at that depth, out[3]=depth in blocks. */
    public static boolean project(double cx, double cy, double cz, float yawDeg, float pitchDeg, float fovDeg,
                                  int sw, int sh, double px, double py, double pz, float[] out) {
        double yaw = Math.toRadians(yawDeg), pitch = Math.toRadians(pitchDeg);
        double cyaw = Math.cos(yaw), syaw = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        double fx = -syaw * cp, fy = -sp, fz = cyaw * cp;
        double rx = -cyaw, ry = 0, rz = -syaw;
        double ux = ry * fz - rz * fy, uy = rz * fx - rx * fz, uz = rx * fy - ry * fx; // right x forward
        double dx = px - cx, dy = py - cy, dz = pz - cz;
        double depth = dx * fx + dy * fy + dz * fz;
        if (depth < 0.15) return false;
        double f = (sh / 2.0) / Math.tan(Math.toRadians(Math.max(10f, Math.min(170f, fovDeg))) / 2.0);
        out[0] = (float) (sw / 2.0 + (dx * rx + dy * ry + dz * rz) / depth * f);
        out[1] = (float) (sh / 2.0 - (dx * ux + dy * uy + dz * uz) / depth * f);
        out[2] = (float) (f / depth);
        out[3] = (float) depth;
        return true;
    }
}
