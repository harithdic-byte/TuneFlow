package com.tuneflow.core.lyrics;

/** Perspective projection of scene items onto a screen: used by the settings preview and by the tests. */
public final class LyricsProject {
    private LyricsProject() {}

    /**
     * Affine approximation of the text-space -> screen mapping of an item (exact at the origin and first-order around
     * it). out = {a,b,c,d,e,f}: sx = a*x + c*y + e, sy = b*x + d*y + f. Returns the pixel scale (focal / depth) or -1
     * when the item is behind the camera.
     */
    public static float affine(LyricsScene3D.Item it, LyricsScene3D.Cam cam, float fovDeg, float w, float h, float[] out) {
        return affine(it, cam, fovDeg, w, h, 1f, 0f, out);
    }

    /** k scales the text axes (line size), dz shifts the plane along its normal in text pixels (extrusion layers). */
    public static float affine(LyricsScene3D.Item it, LyricsScene3D.Cam cam, float fovDeg, float w, float h, float k, float dz, float[] out) {
        double px = it.px + it.m[6] * k * dz, py = it.py + it.m[7] * k * dz, pz = it.pz + it.m[8] * k * dz;
        double[] o = pt(px, py, pz, cam, fovDeg, w, h);
        if (o == null) return -1f;
        double[] x = pt(px + it.m[0] * k * 20, py + it.m[1] * k * 20, pz + it.m[2] * k * 20, cam, fovDeg, w, h);
        double[] y = pt(px + it.m[3] * k * 20, py + it.m[4] * k * 20, pz + it.m[5] * k * 20, cam, fovDeg, w, h);
        if (x == null || y == null) return -1f;
        out[0] = (float) ((x[0] - o[0]) / 20); out[1] = (float) ((x[1] - o[1]) / 20);
        out[2] = (float) ((y[0] - o[0]) / 20); out[3] = (float) ((y[1] - o[1]) / 20);
        out[4] = (float) o[0]; out[5] = (float) o[1];
        return (float) o[2];
    }

    /** Project a world point: {sx, sy, pixelsPerBlock} or null when behind the camera. */
    public static double[] pt(double wx, double wy, double wz, LyricsScene3D.Cam cam, float fovDeg, float w, float h) {
        double yaw = Math.toRadians(cam.yawDeg()), pit = Math.toRadians(cam.pitchDeg());
        double[] f = { -Math.sin(yaw) * Math.cos(pit), -Math.sin(pit), Math.cos(yaw) * Math.cos(pit) };
        double[] r = { -Math.cos(yaw), 0, -Math.sin(yaw) };
        double[] u = LyricsScene3D.up(r, f);
        double dx = wx - cam.x(), dy = wy - cam.y(), dz = wz - cam.z();
        double z = dx*f[0] + dy*f[1] + dz*f[2];
        if (z < 0.05) return null;
        double x = dx*r[0] + dy*r[1] + dz*r[2], yy = dx*u[0] + dy*u[1] + dz*u[2];
        double focal = (h / 2.0) / Math.tan(Math.toRadians(fovDeg) / 2.0);
        return new double[] { w / 2.0 + x / z * focal, h / 2.0 - yy / z * focal, focal / z };
    }
}
