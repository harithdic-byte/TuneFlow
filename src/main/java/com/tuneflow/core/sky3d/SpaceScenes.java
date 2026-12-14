package com.tuneflow.core.sky3d;

import com.tuneflow.core.render3d.Emitter;

import static com.tuneflow.core.sky3d.SceneUtil.*;
import static com.tuneflow.core.sky3d.SkyKit.*;

/** Deep-space looks: stars + moon, galaxy, ringed planet, pulsar, supernova, twin suns, meteors, warp. */
final class SpaceScenes {
    private SpaceScenes() {}

    static final SkyScene3D STARRY = scene("starry", (e, c) -> {
        base(e, c, 0.30f, c.n(140, 240, 380), 0.0032f, 0);
        nebula(e, c, 250, 28, c.R * 0.98f, c.R * 0.5f, c.l2, 0.05f * c.vis, c.n(3, 5, 8), 1);
        float[] d = new float[3];
        dir(205, 36, d);
        if (c.visible(d[0], d[1], d[2], 0.2f)) {
            e.push().translate(d[0] * c.R * 0.9f, d[1] * c.R * 0.9f, d[2] * c.R * 0.9f);
            bandedSphere(e, c.R * 0.052f, c.n(5, 7, 10), c.n(10, 14, 20), new int[] { 0xFFB9C2D6, 0xFFD6DCEB, 0xFF9AA4BA, 0xFFE4E9F5 }, c.t * 0.01, false);
            e.pop();
            face(e, d[0], d[1], d[2], c.R * 0.89f);
            halo(e, c.R * 0.15f, 0xFFDCE8FF, 0.45f * c.vis, c.n(3, 4, 6), c.n(12, 18, 28));
            e.pop();
        }
        meteors(e, c, c.n(2, 3, 5), 1f, 0xFFE8F2FF, 60f, 60f);
        weather(e, c);
    });

    static final SkyScene3D GALAXY = scene("galaxy", (e, c) -> {
        base(e, c, 0.28f, c.n(80, 150, 250), 0.003f, 2);
        float[] d = new float[3];
        dir(150, 34, d);
        float dist = c.R * 0.85f, rad = c.R * 0.34f;
        if (!c.visible(d[0], d[1], d[2], rad / dist + 0.1f)) return;
        nebula(e, c, 150, 34, dist, rad * 1.5f, c.l2, 0.07f * c.vis, c.n(4, 6, 10), 5);
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist).rotX(-62f).rotY((float) (c.t * 1.2));
        int n = c.n(120, 220, 360);
        for (int i = 0; i < n; i++) {
            int arm = i % 3;
            float r = 0.06f + 0.94f * (float) Math.pow(h(i, 701), 0.7);
            float th = arm * 2.0944f + r * 3.6f + (h(i, 703) - 0.5f) * (0.5f + 0.4f * r);
            float y = (h(i, 705) - 0.5f) * rad * 0.07f * (1.1f - r);
            float x = r * rad * cos(th), z = r * rad * sin(th);
            int col = mix(c.l1, c.l2, r * 0.9f + 0.1f * h(i, 707));
            float s = rad * (0.012f + 0.02f * h(i, 709)) * (1.2f - 0.6f * r);
            e.cube(x, y, z, s, al(mix(col, 0xFFFFFFFF, 0.25f * (1 - r)), (0.5f + 0.5f * h(i, 711)) * c.vis), true);
        }
        e.sphere(rad * 0.1f, c.n(3, 4, 6), c.n(6, 9, 12), al(mix(c.l1, 0xFFFFFFFF, 0.6f), 0.9f * c.vis), true);
        e.pop();
        face(e, d[0], d[1], d[2], dist * 0.99f);
        halo(e, rad * 0.55f, mix(c.l1, 0xFFFFFFFF, 0.4f), 0.5f * c.vis, c.n(3, 4, 6), c.n(12, 18, 28));
        e.pop();
    });

    static final SkyScene3D GIANT_PLANET = scene("giant_planet", (e, c) -> {
        base(e, c, 0.28f, c.n(110, 200, 320), 0.003f, 3);
        float[] d = new float[3];
        dir(125, 24, d);
        float dist = c.R * 0.8f, r = c.R * 0.15f;
        if (!c.visible(d[0], d[1], d[2], r * 3.4f / dist)) return;
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
        e.push().rotZ(-12f);
        bandedSphere(e, r, c.n(8, 12, 16), c.n(12, 18, 26), new int[] { c.l1, mix(c.l1, 0xFFFFFFFF, 0.3f), mix(c.l1, c.l2, 0.5f), mix(c.l1, 0xFF3A2A1A, 0.4f), c.l2 }, c.t * 0.03, false);
        e.pop();
        // rings: real annuli in a tilted plane, one dark gap, two tones
        e.push().rotX(72f).rotZ(18f);
        int seg = c.n(24, 36, 52);
        ring(e, r * 1.35f, r * 1.75f, seg, al(mix(c.l1, 0xFFFFFFFF, 0.2f), 0.85f * c.vis), false);
        ring(e, r * 1.85f, r * 2.35f, seg, al(mix(c.l2, c.l1, 0.5f), 0.7f * c.vis), false);
        ring(e, r * 2.4f, r * 2.55f, seg, al(0xFFFFFFFF, 0.3f * c.vis), true);
        e.pop();
        // two moons on their own orbits (real depth: one passes in front, one behind)
        for (int m = 0; m < 2; m++) {
            double a = c.t * (0.15 + 0.1 * m) + m * 2.4;
            e.push().translate((float) (Math.cos(a) * r * (3.0f + m)), (float) (Math.sin(a * 0.7) * r * 0.4f), (float) (Math.sin(a) * r * (3.0f + m)));
            e.sphere(r * (0.12f - 0.03f * m), c.n(3, 4, 6), c.n(6, 8, 10), 0xFFD8D2C8, false);
            e.pop();
        }
        e.pop();
        face(e, d[0], d[1], d[2], dist * 0.97f);
        halo(e, r * 3f, c.l1, 0.14f * c.vis, c.n(2, 3, 4), c.n(12, 18, 24));
        e.pop();
    });

    static final SkyScene3D PULSAR = scene("pulsar", (e, c) -> {
        base(e, c, 0.28f, c.n(100, 180, 280), 0.003f, 4);
        float[] d = new float[3];
        dir(20, 38, d);
        float dist = c.R * 0.85f;
        if (!c.visible(d[0], d[1], d[2], 0.7f)) return;
        float pulse = 0.7f + 0.3f * sin(c.t * 9f) + 0.3f * c.beat;
        face(e, d[0], d[1], d[2], dist);
        halo(e, c.R * 0.12f * pulse, c.l1, 0.7f * c.vis, c.n(4, 5, 7), c.n(14, 20, 28));
        disc(e, c.R * 0.012f, 12, al(0xFFFFFFFF, c.vis), true);
        // expanding shock rings in the plane facing the viewer
        for (int k = 0; k < 3; k++) {
            float f = (float) ((c.t * 0.22 + k / 3.0) % 1.0);
            ring(e, c.R * (0.05f + 0.3f * f), c.R * (0.055f + 0.3f * f) + c.R * 0.004f, c.n(20, 32, 48), al(c.l1, (1f - f) * 0.6f * c.vis), true);
        }
        e.pop();
        // two opposite beams sweeping around an axis (real 3D cones made of boxes)
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist).rotZ(25f).rotY((float) (c.t * 70));
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < c.n(3, 4, 6); k++) {
                float f = (float) k / c.n(3, 4, 6);
                e.box(0, 0, s * c.R * (0.12f + 0.14f * k), c.R * (0.008f + 0.02f * f), c.R * (0.008f + 0.02f * f), c.R * 0.24f, al(mix(c.l2, c.l1, f), (0.75f - 0.55f * f) * c.vis), true);
            }
        }
        e.pop();
    });

    static final SkyScene3D SUPERNOVA = scene("supernova", (e, c) -> {
        base(e, c, 0.28f, c.n(100, 180, 280), 0.003f, 5);
        float[] d = new float[3];
        dir(300, 40, d);
        float dist = c.R * 0.85f;
        if (!c.visible(d[0], d[1], d[2], 0.8f)) return;
        float pulse = 0.8f + 0.2f * sin(c.t * 2.4f) + 0.25f * c.beat;
        e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
        e.sphere(c.R * 0.035f * pulse, c.n(4, 6, 8), c.n(8, 12, 16), al(0xFFFFFFFF, c.vis), true);
        int rays = c.n(10, 18, 28);
        for (int i = 0; i < rays; i++) {
            float u = h(i, 801) * 2 - 1, a = h(i, 803) * TAU, r = (float) Math.sqrt(1 - u * u);
            float len = c.R * (0.12f + 0.2f * h(i, 805)) * (0.7f + 0.3f * sin(c.t * 1.7 + i));
            e.line(0, 0, 0, r * cos(a) * len, u * len, r * sin(a) * len, c.R * 0.004f, al(mix(c.l2, 0xFFFFFFFF, 0.4f), 0.6f * c.vis), true);
        }
        // expanding shell of ejecta (3D sphere of points)
        float f = (float) ((c.t * 0.12) % 1.0), rs = c.R * (0.05f + 0.28f * f);
        int pts = c.n(30, 60, 110);
        for (int i = 0; i < pts; i++) {
            float u = h(i, 807) * 2 - 1, a = h(i, 809) * TAU, r = (float) Math.sqrt(1 - u * u);
            e.cube(r * cos(a) * rs, u * rs, r * sin(a) * rs, c.R * 0.006f, al(mix(c.l2, c.l1, h(i, 811)), (1f - f) * 0.8f * c.vis), true);
        }
        e.pop();
        face(e, d[0], d[1], d[2], dist * 0.99f);
        halo(e, c.R * 0.22f * pulse, c.l2, 0.5f * c.vis, c.n(3, 5, 7), c.n(14, 20, 28));
        e.pop();
    });

    static final SkyScene3D TWIN_SUNS = scene("twin_suns", (e, c) -> {
        base(e, c, 0.45f, c.n(30, 60, 100), 0.003f, 6);
        float[] d = new float[3];
        float[][] sun = { { 18f, 9f, 0.07f, 0.9f }, { 52f, 16f, 0.045f, 0.75f } };
        for (int k = 0; k < 2; k++) {
            dir(sun[k][0], sun[k][1], d);
            float dist = c.R * sun[k][3], r = c.R * sun[k][2];
            body(e, c, d[0], d[1], d[2], dist, r, k == 0 ? c.l1 : c.l2, mix(k == 0 ? c.l1 : c.l2, 0xFFFFFFFF, 0.55f), 0.7f * c.vis);
        }
        for (int i = 0; i < c.n(3, 5, 8); i++) {
            float az = 10f + 70f * h(i, 821) + (float) c.t * 0.3f * (0.5f + h(i, 823));
            dir(az, 14f + 14f * h(i, 825), d);
            cloud(e, c, d[0], d[1], d[2], c.R * (0.5f + 0.4f * h(i, 827)), c.R * 0.16f, al(mix(c.horizon, c.l1, 0.5f), 0.55f * c.vis), al(mix(c.top, c.l2, 0.4f), 0.55f * c.vis), c.n(3, 3, 4), i);
        }
        dir(200f, 30f, d);
        body(e, c, d[0], d[1], d[2], c.R * 0.8f, c.R * 0.03f, 0xFF8A6A9A, 0xFFE0C8F0, 0.2f * c.vis);
    });

    static final SkyScene3D METEORS = scene("meteors", (e, c) -> {
        base(e, c, 0.28f, c.n(120, 220, 340), 0.003f, 7);
        meteors(e, c, c.n(6, 12, 20), 1.2f, 0xFFFFFFFF, 0f, 55f);
        float[] d = new float[3];
        dir(0f, 55f, d);
        if (c.visible(d[0], d[1], d[2], 0.2f)) { face(e, d[0], d[1], d[2], c.R * 0.9f); halo(e, c.R * 0.05f, c.l2, 0.25f * c.vis, 3, 14); e.pop(); }
    });

    /** Stars flying past the viewer: streaks along the view axis at many distances (depth wraps forever). */
    static final SkyScene3D WARP = scene("warp", (e, c) -> {
        dome(e, c, 0.22f * c.vis);
        int n = c.n(60, 110, 190);
        for (int i = 0; i < n; i++) {
            float a = h(i, 901) * TAU, rr = (0.15f + 0.85f * h(i, 903)) * c.R * 0.55f;
            float z = (float) ((h(i, 905) * 1.0 + c.t * 0.35 * (0.5 + h(i, 907))) % 1.0);
            float zz = -c.R * 0.1f + c.R * 1.0f * z;                               // moves from far (+) to behind
            float fz = c.R - zz;
            float x = rr * cos(a), y = rr * sin(a) * 0.6f + c.R * 0.15f;
            if (!c.visible(x / c.R, y / c.R, fz / c.R, 0.5f)) { /* still cheap: skip only when outside the view */ }
            float len = c.R * (0.05f + 0.22f * z);
            int col = i % 5 == 0 ? mix(c.l1, 0xFFFFFFFF, 0.5f) : 0xFFFFFFFF;
            float sg = i % 2 == 0 ? 1f : -1f;   // tunnel opens both ways along the Z axis so it is seen from either side
            streak(e, x * sg, y, fz * sg, 0, 0, len * sg, c.R * 0.004f * (0.5f + z), al(col, (0.25f + 0.75f * z) * c.vis));
        }
        for (int i = 0; i < c.n(0, 2, 4); i++) {  // nebula tunnel glow
            nebula(e, c, 0f, 30f, c.R * 0.95f, c.R * 0.6f, c.l2, 0.04f * c.vis, 3, 20 + i);
        }
    });
}
