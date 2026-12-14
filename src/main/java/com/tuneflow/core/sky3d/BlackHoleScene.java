package com.tuneflow.core.sky3d;

import com.tuneflow.core.render3d.BlackHoleModel;
import com.tuneflow.core.render3d.Emitter;
import com.tuneflow.core.render3d.StarDome;

import static com.tuneflow.core.sky3d.SceneUtil.*;
import static com.tuneflow.core.sky3d.SkyKit.*;

/**
 * The black-hole sky: horizon, accretion disk, lensing, jets and particles come from {@link BlackHoleModel}; on top of it
 * this scene adds orbiting gas and dust clouds (far half behind the horizon, near half in front), a lensed star dome and a
 * cinematic backdrop of nebulae and a distant galaxy band.
 */
final class BlackHoleScene {
    private BlackHoleScene() {}

    static final float AZ_DEG = 35f, EL_DEG = 26f;

    static final SkyScene3D SCENE = new SkyScene3D() {
        @Override public String id() { return "black_hole"; }

        @Override public void build(Emitter e, SkyCtx c) {
            double az = Math.toRadians(AZ_DEG), el = Math.toRadians(EL_DEG);
            float dx = (float) (-Math.sin(az) * Math.cos(el)), dy = (float) Math.sin(el), dz = (float) (Math.cos(az) * Math.cos(el));
            float dist = c.R, rs = dist * 0.065f;
            dome(e, c, 0.30f * c.vis);
            // cinematic backdrop: faint nebulae of both disk colours + a far galaxy band
            nebula(e, c, 260f, 22f, dist * 1.0f, c.R * 0.55f, c.l2, 0.05f * c.vis, c.n(3, 5, 8), 30);
            nebula(e, c, 120f, 50f, dist * 1.0f, c.R * 0.45f, c.l1, 0.04f * c.vis, c.n(2, 4, 6), 33);
            float shadow = rs / dist;
            StarDome.build(e, c.n(90, 180, 300), c.t, c.vis, dx, dy, dz, dist * 1.02f, dist * 0.0026f, shadow, shadow * 1.15f);
            if (!c.visible(dx, dy, dz, 0.5f)) return;
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, -dz)), pitch = (float) Math.toDegrees(Math.asin(dy));
            e.push().translate(dx * dist, dy * dist, dz * dist).rotY(yaw).rotX(pitch).scale(rs);
            gas(e, c, false);
            BlackHoleModel.build(e, c.t, c.quality, c.vis, c.l1, c.l2);
            gas(e, c, true);
            e.pop();
        }
    };

    /** Orbiting gas (hot, glowing, differential rotation) and a dust lane (cool, dark) in the disk plane, in hole units. */
    static void gas(Emitter e, SkyCtx c, boolean near) {
        int gasN = c.n(8, 14, 22), dustN = c.n(5, 8, 12);
        e.push().rotX(BlackHoleModel.TILT_DEG);
        for (int i = 0; i < gasN + dustN; i++) {
            boolean dust = i >= gasN;
            float r = dust ? 7.5f + 6f * h(i, 1201) : 2.1f + 6.2f * (float) Math.pow(h(i, 1203), 1.3);
            double th = h(i, 1205) * TAU + c.t * 0.9 * Math.pow(r, -1.5) * (dust ? 0.6 : 1.0);
            float x = r * (float) Math.cos(th), z = r * (float) Math.sin(th);
            if ((z > 0) != near) continue;
            float y = (h(i, 1207) - 0.5f) * 0.5f * (0.3f + r * 0.12f);
            float s = (dust ? 0.9f : 0.28f) + 0.1f * r * h(i, 1209);
            float heat = 1f - Math.min(1f, (r - 2f) / 7f);
            e.push().translate(x, y, z).scale(1f, 0.45f, 1f);
            if (dust) {
                e.sphere(s, 3, c.n(5, 6, 8), SkyKit.al(0xFF2A1408, 0.30f * c.vis), false);
            } else {
                e.sphere(s, 3, c.n(5, 6, 8), SkyKit.al(mix(c.l2, mix(c.l1, 0xFFFFFFFF, 0.5f), heat), (0.14f + 0.2f * heat) * c.vis), true);
            }
            e.pop();
        }
        e.pop();
    }
}
