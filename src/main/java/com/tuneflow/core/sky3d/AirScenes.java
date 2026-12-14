package com.tuneflow.core.sky3d;

import com.tuneflow.core.render3d.Emitter;

import static com.tuneflow.core.sky3d.SceneUtil.*;
import static com.tuneflow.core.sky3d.SkyKit.*;

/** Weather-and-sunset looks: volumetric clouds, eclipse, golden hour, aurora curtains. */
final class AirScenes {
    private AirScenes() {}

    /** Three cloud decks at different distances and heights, drifting at different speeds (real parallax between them). */
    static void clouds(Emitter e, SkyCtx c, int col, int shade, float drift, float amount) {
        float[] d = new float[3];
        int per = Math.max(1, Math.round(c.n(2, 3, 4) * amount));
        for (int layer = 0; layer < 3; layer++) {
            float dist = c.R * (0.45f + 0.25f * layer), speed = drift * (1.6f - 0.5f * layer);
            for (int i = 0; i < per; i++) {
                float az = 360f * h(i * 3 + layer, 851) + (float) c.t * speed;
                dir(az, 10f + 16f * layer + 14f * h(i, 853 + layer), d);
                cloud(e, c, d[0], d[1], d[2], dist, c.R * (0.12f + 0.05f * layer), al(col, 0.8f * c.vis), al(shade, 0.85f * c.vis), c.n(3, 3, 4), i + layer * 17);
            }
        }
    }

    static SkyScene3D cloudy(String id, float domeA, float amount, boolean sun, boolean lightning) {
        return scene(id, (e, c) -> {
            base(e, c, domeA, c.n(0, 30, 60), 0.003f, 8);
            float[] d = new float[3];
            if (sun) { dir(40f, 7f, d); body(e, c, d[0], d[1], d[2], c.R * 0.9f, c.R * 0.05f, c.l1, mix(c.l1, 0xFFFFFFFF, 0.6f), 0.8f * c.vis); }
            clouds(e, c, mix(c.horizon, 0xFFFFFFFF, 0.35f), mix(c.top, c.horizon, 0.3f), 0.5f, amount);
            if (lightning) {
                double ph = (c.t / 5.5) % 1.0;
                if (ph < 0.06) {                                    // a flash lasts ~0.33 s
                    int k = (int) (c.t / 5.5);
                    float az = 360f * h(k, 861);
                    dir(az, 45f, d);
                    float R = c.R * 0.6f, f = 1f - (float) ph / 0.06f;
                    if (c.visible(d[0], d[1], d[2], 0.4f)) {
                        bolt(e, d[0] * R, d[1] * R, d[2] * R, d[0] * R * 1.2f, R * 0.05f, d[2] * R * 1.2f, 9, R * 0.12f, R * 0.012f, al(0xFFE8F0FF, f * c.vis), 870 + k, c.t);
                        face(e, d[0], d[1], d[2], c.R * 0.58f);
                        halo(e, R * 0.35f, 0xFFBFD6FF, 0.5f * f * c.vis, 3, 16);
                        e.pop();
                    }
                }
            }
            weather(e, c);
        });
    }

    static final SkyScene3D SAKURA = scene("sakura", (e, c) -> {
        base(e, c, 0.40f, c.n(0, 20, 40), 0.003f, 9);
        float[] d = new float[3];
        dir(35f, 6f, d);
        body(e, c, d[0], d[1], d[2], c.R * 0.92f, c.R * 0.06f, mix(c.l1, 0xFFFFD8E8, 0.4f), c.l2, 0.8f * c.vis);
        clouds(e, c, mix(c.l1, 0xFFFFFFFF, 0.3f), mix(c.horizon, c.top, 0.4f), 0.4f, 0.9f);
        weather(e, c);
    });

    static final SkyScene3D BLOOD_MOON = scene("blood_moon", (e, c) -> {
        base(e, c, 0.42f, c.n(30, 70, 120), 0.003f, 10);
        float[] d = new float[3];
        dir(160f, 38f, d);
        float dist = c.R * 0.88f, r = c.R * 0.07f;
        if (c.visible(d[0], d[1], d[2], 0.4f)) {
            e.push().translate(d[0] * dist, d[1] * dist, d[2] * dist);
            e.sphere(r, c.n(6, 8, 12), c.n(10, 14, 20), 0xFF12050A, false);              // the dark eclipsed disc
            e.pop();
            face(e, d[0], d[1], d[2], dist * 0.985f);                                         // glowing corona just behind/around
            ring(e, r * 1.0f, r * 1.12f, c.n(20, 32, 48), al(0xFFFF4A2A, 0.9f * c.vis), true);
            halo(e, r * 3.4f, c.l1, 0.45f * c.vis, c.n(4, 5, 7), c.n(14, 20, 28));
            e.pop();
        }
        clouds(e, c, mix(c.l1, 0xFF3A0A10, 0.6f), 0xFF1A0508, 0.35f, 0.8f);
        weather(e, c);
    });

    static final SkyScene3D GOLDEN_HOUR = scene("golden_hour", (e, c) -> {
        base(e, c, 0.45f, c.n(0, 30, 60), 0.003f, 11);
        float[] d = new float[3];
        dir(25f, 8f, d);
        body(e, c, d[0], d[1], d[2], c.R * 0.92f, c.R * 0.07f, c.l1, mix(c.l1, 0xFFFFFFFF, 0.5f), 0.9f * c.vis);
        clouds(e, c, mix(c.l1, 0xFFFFFFFF, 0.2f), mix(c.l2, c.horizon, 0.5f), 0.45f, 0.9f);
        fireflies(e, c, c.n(14, 26, 44), 0xFFFFE08A);
    });

    /** Aurora: layered curtains at three distances plus a faint star shell. Colours come from the preset (album tint for "music"). */
    static SkyScene3D aurora(String id) {
        return scene(id, (e, c) -> {
            base(e, c, 0.32f, c.n(90, 170, 280), 0.0032f, 12);
            float a = (0.5f + 0.7f * c.auroraAmount) * c.vis;
            int segs = c.n(10, 16, 24), bands = c.n(3, 4, 5);
            curtain(e, c, -75f, 75f, 8f, 34f, c.R * 0.98f, segs, bands, c.l1, c.l2, 0.55f * a, c.t, 1.0f, 0);
            curtain(e, c, -40f, 110f, 14f, 30f, c.R * 0.78f, segs, bands, c.l2, c.l1, 0.45f * a, c.t * 1.2, 1.3f, 5);
            if (c.quality >= 1) curtain(e, c, -110f, 30f, 6f, 26f, c.R * 0.58f, segs / 2 + 2, bands - 1, c.l1, mix(c.l2, 0xFFFFFFFF, 0.3f), 0.35f * a, c.t * 0.8, 1.6f, 9);
            weather(e, c);
        });
    }
}
