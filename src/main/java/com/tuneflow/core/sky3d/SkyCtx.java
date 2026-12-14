package com.tuneflow.core.sky3d;

/**
 * Everything a 3D sky scene needs for one frame. The emitter origin is the sky ANCHOR (a point that follows the camera
 * with a limited lag), so near layers really shift against far layers when the player moves. Lengths are blocks;
 * {@link #R} is the sky radius, scenes place objects at fractions of it (0.25R .. 1.0R) to get real depth.
 */
public final class SkyCtx {
    public double t;                    // animated seconds (already multiplied by the speed setting)
    public int top, horizon, l1, l2;    // opaque ARGB palette of the preset (tinted by the album when "music")
    public float vis = 1f;              // overall visibility 0..1 (strength, night, rain, fade in/out)
    public float beat;                  // 0..1 music pulse
    public float starAmount = 1f, auroraAmount = 0.5f;
    public int quality = 2;             // 0 low, 1 medium, 2 high (detail level; never "flat")
    public float R = 80f;               // sky radius in blocks
    public float fx, fy = 0, fz = 1;    // camera forward (unit), for culling
    public float camX, camY, camZ;      // camera position relative to the anchor (for near particles / weather)
    public String weather = "NONE";     // NONE RAIN SNOW EMBERS PETALS
    public float weatherAmount = 0.6f;
    public float cullCos = -2f;         // objects whose direction dot forward is below this (minus their size) are skipped

    /** Picks a count for the quality level. */
    public int n(int low, int mid, int high) { return quality >= 2 ? high : quality == 1 ? mid : low; }

    /** Is a sphere of angular radius {@code ang} (radians) in direction d (unit) possibly inside the view? */
    public boolean visible(float dx, float dy, float dz, float ang) {
        if (cullCos <= -1.5f) return true;
        float dot = fx * dx + fy * dy + fz * dz;
        return dot > Math.cos(Math.min(3.1f, Math.acos(Math.max(-1f, Math.min(1f, cullCos))) + ang));
    }

    public SkyCtx copy() {
        SkyCtx c = new SkyCtx();
        c.t = t; c.top = top; c.horizon = horizon; c.l1 = l1; c.l2 = l2; c.vis = vis; c.beat = beat; c.starAmount = starAmount;
        c.auroraAmount = auroraAmount; c.quality = quality; c.R = R; c.fx = fx; c.fy = fy; c.fz = fz; c.camX = camX; c.camY = camY;
        c.camZ = camZ; c.weather = weather; c.weatherAmount = weatherAmount; c.cullCos = cullCos;
        return c;
    }
}
