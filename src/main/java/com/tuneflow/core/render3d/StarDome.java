package com.tuneflow.core.render3d;

import com.tuneflow.core.color.Argb;

/**
 * A fixed field of stars on a sphere around the camera (world-fixed directions, so they stay put as the camera turns),
 * with the black hole's gravitational lens applied: stars near the hole are pushed outward and brightened, and the
 * ones that would fall behind the shadow disappear. Emitter origin = camera; directions are unit vectors.
 */
public final class StarDome {
    private StarDome() {}

    public static final int MAX_STARS = 360;

    /** Direction of star i (unit vector) written to out[0..2]; deterministic. */
    public static void direction(int i, float[] out) {
        float u = BlackHoleModel.hash(i, 101) * 2f - 1f;
        float a = BlackHoleModel.hash(i, 103) * 6.2831853f;
        float r = (float) Math.sqrt(1 - u * u);
        out[0] = r * (float) Math.cos(a); out[1] = u; out[2] = r * (float) Math.sin(a);
    }

    /**
     * Lens equation for a point mass: apparent angle = 0.5 * (theta + sqrt(theta^2 + 4 thetaE^2)). Returns the apparent
     * angular distance from the hole for a star at true angular distance {@code theta} (radians).
     */
    public static float apparentAngle(float theta, float thetaE) {
        return 0.5f * (theta + (float) Math.sqrt(theta * theta + 4 * thetaE * thetaE));
    }

    /**
     * @param hx,hy,hz  unit direction towards the hole
     * @param dist      radius of the dome in blocks; @param size star size in blocks at that distance
     * @param shadow    angular radius of the hole's shadow (radians); @param thetaE Einstein angle (radians)
     */
    public static void build(Emitter e, int count, double t, float alphaScale, float hx, float hy, float hz,
                             float dist, float size, float shadow, float thetaE) {
        if (alphaScale <= 0.01f) return;
        float[] d = new float[3];
        float prevA = e.alpha();
        // a basis perpendicular to the hole direction, for pushing stars outward
        float ux, uy, uz;
        if (Math.abs(hy) < 0.9f) { ux = hz; uy = 0; uz = -hx; } else { ux = 1; uy = 0; uz = 0; }
        float ul = (float) Math.sqrt(ux * ux + uy * uy + uz * uz); ux /= ul; uy /= ul; uz /= ul;
        float vx = hy * uz - hz * uy, vy = hz * ux - hx * uz, vz = hx * uy - hy * ux;
        for (int i = 0; i < Math.min(count, MAX_STARS); i++) {
            direction(i, d);
            float dot = Math.max(-1f, Math.min(1f, d[0] * hx + d[1] * hy + d[2] * hz));
            float theta = (float) Math.acos(dot);
            float boost = 1f;
            if (theta < 0.7f && dot > 0) {
                float ap = apparentAngle(theta, thetaE);
                if (ap < shadow) continue;                                   // hidden by the shadow
                // tangent direction away from the hole
                float tx = d[0] - dot * hx, ty = d[1] - dot * hy, tz = d[2] - dot * hz;
                float tl = (float) Math.sqrt(tx * tx + ty * ty + tz * tz);
                if (tl > 1e-5f) {
                    tx /= tl; ty /= tl; tz /= tl;
                    float c = (float) Math.cos(ap), s = (float) Math.sin(ap);
                    d[0] = hx * c + tx * s; d[1] = hy * c + ty * s; d[2] = hz * c + tz * s;
                }
                boost = 1f + 2.2f * (float) Math.exp(-(ap - shadow) / (thetaE * 1.5f));
            }
            float tw = 0.55f + 0.45f * (float) Math.sin(t * (0.8 + 2.4 * BlackHoleModel.hash(i, 107)) + i);
            float mag = 0.35f + 0.65f * BlackHoleModel.hash(i, 109);
            int a = Math.round(255 * Math.min(1f, mag * tw * boost) * alphaScale);
            if (a < 6) continue;
            float temp = BlackHoleModel.hash(i, 113);
            int col = temp < 0.2f ? 0xFFAFC8FF : temp > 0.8f ? 0xFFFFD6A8 : 0xFFFFFFFF;
            float sz = size * (0.6f + 1.0f * mag) * (0.8f + 0.5f * (boost - 1f) * 0.3f + 0.2f);
            // billboard facing the origin (camera)
            float yaw = (float) Math.toDegrees(Math.atan2(-d[0], -d[2])), pitch = (float) Math.toDegrees(Math.asin(Math.max(-1f, Math.min(1f, d[1]))));
            e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist).rotY(yaw).rotX(pitch);
            e.sq(0, 0, 0, sz, Argb.withAlpha(col, a), true);
            e.pop();
        }
        e.alpha(prevA);
    }
}
