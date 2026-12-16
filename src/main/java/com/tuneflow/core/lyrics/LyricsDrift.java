package com.tuneflow.core.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Flying lyrics: every sung line becomes its own object with a world position. It is spawned in front of the player
 * (along the gaze at that moment) and then moves along an analytic trajectory of its age, so
 *  - the position is independent from the camera afterwards (turning or walking changes the perspective for real),
 *  - the motion depends only on elapsed animation time, not on FPS, and cannot drift or jump,
 *  - a pause freezes ages (the same LyricsAnim clock as the stage mode).
 * Pure math; the renderer turns the resulting items into text.
 */
public final class LyricsDrift {
    private static final class Entry {
        int line; double age, life, killAt = Double.MAX_VALUE;
        double ox, oy, oz;                    // spawn position
        double[] f, r, u;                     // gaze basis captured at spawn
        LyricsConfig.FlyPreset kind;
        float phase, sx, sy, spin;            // per-entry randomness (sx/sy: lateral/vertical start offsets)
    }

    private final List<Entry> active = new ArrayList<>();
    private String key = "";
    private int lastIdx = Integer.MIN_VALUE;
    private final Random rnd = new Random(7);
    public int spawned;

    public int activeCount() { return active.size(); }
    public void clear() { active.clear(); lastIdx = Integer.MIN_VALUE; }

    public void update(LyricsConfig c, String trackKey, int curIdx, LyricsScene3D.Cam cam, LyricsAnim anim) {
        String k = trackKey == null ? "" : trackKey;
        if (!k.equals(key)) { key = k; active.clear(); lastIdx = Integer.MIN_VALUE; }     // song changed: nothing old survives
        double dt = anim.dtEff;
        for (Entry e : active) e.age += dt;
        active.removeIf(e -> e.age >= Math.min(e.life, e.killAt));
        if (curIdx != lastIdx) {
            lastIdx = curIdx;
            if (curIdx >= 0) spawn(c, curIdx, cam);
        }
        while (active.size() > c.maxActive) {                     // too many: the oldest fades out quickly instead of vanishing
            Entry old = null;
            for (Entry e : active) if (e.killAt == Double.MAX_VALUE && (old == null || e.age > old.age)) old = e;
            if (old == null) break;
            old.killAt = old.age + 0.6;
            if (activeAlive() <= c.maxActive) break;
        }
    }

    private int activeAlive() { int n = 0; for (Entry e : active) if (e.killAt == Double.MAX_VALUE) n++; return n; }

    private void spawn(LyricsConfig c, int line, LyricsScene3D.Cam cam) {
        Entry e = new Entry();
        e.line = line; e.life = Math.max(2.0, c.flyLife);
        double[] f = LyricsScene3D.fwd(cam.yawDeg(), cam.pitchDeg()), r = LyricsScene3D.right(cam.yawDeg()), u = LyricsScene3D.up(r, f);
        e.f = f; e.r = r; e.u = u;
        e.phase = rnd.nextFloat() * 6.2832f; e.spin = rnd.nextFloat() * 2f - 1f;
        float spread = c.spawnSpread;
        e.sx = (rnd.nextFloat() * 2f - 1f) * spread; e.sy = (rnd.nextFloat() * 2f - 1f) * spread * 0.45f;
        LyricsConfig.FlyPreset kind = c.flyPreset;
        if (kind == LyricsConfig.FlyPreset.RANDOM_CINEMATIC) {
            LyricsConfig.FlyPreset[] all = LyricsConfig.FlyPreset.values();
            do { kind = all[rnd.nextInt(all.length)]; } while (kind == LyricsConfig.FlyPreset.RANDOM_CINEMATIC);
        }
        e.kind = kind;
        double D = c.spawnDistance;
        e.ox = cam.x() + f[0] * D + r[0] * e.sx + u[0] * (c.spawnHeight + e.sy);
        e.oy = cam.y() + f[1] * D + r[1] * e.sx + u[1] * (c.spawnHeight + e.sy);
        e.oz = cam.z() + f[2] * D + r[2] * e.sx + u[2] * (c.spawnHeight + e.sy);
        active.add(e); spawned++;
    }

    /** Local offsets (right, up, toward-player) and extra rotation/scale of an entry at its age. */
    private static void trajectory(LyricsConfig c, Entry e, double[] out) {
        double t = e.age, I = c.flyIntensity, sp = c.flySpeed, ph = e.phase;
        double dx = 0, dy = 0, dz = 0, ry = 0, rx = 0, rz = 0, sc = 1;
        switch (e.kind) {
            case CINEMATIC_FLOAT -> {
                dz = 0.45 * sp * t;
                dy = Math.sin(t * 0.9 + ph) * 0.18 * I; dx = Math.sin(t * 0.6 + ph * 1.3) * 0.22 * I;
                ry = Math.sin(t * 0.5 + ph) * 9 * I; rz = Math.sin(t * 0.7 + ph) * 2.5 * I;
            }
            case FLYING -> {
                dz = 1.6 * sp * t;                                                         // rushes toward the player
                dx = Math.sin(t * 0.8 + ph) * 0.12 * I; dy = Math.sin(t * 1.1 + ph) * 0.1 * I;
                ry = e.sx > 0 ? -12 * I : 12 * I; sc = 1 + 0.05 * Math.sin(t * 2.0 + ph) * I;
            }
            case DEEP_SPACE -> {
                dz = -0.9 * sp * t;                                                        // recedes into the distance
                dy = Math.sin(t * 0.4 + ph) * 0.12 * I; rz = Math.sin(t * 0.3 + ph) * 3 * I;
                sc = 1 + 0.1 * Math.sin(t * 0.8) * I;
            }
            case SLOW_DRIFT -> {
                dx = (e.sx >= 0 ? -1 : 1) * 0.28 * sp * t; dz = 0.18 * sp * t;
                dy = Math.sin(t * 0.35 + ph) * 0.08 * I; ry = Math.sin(t * 0.3 + ph) * 5 * I;
            }
            case SPIRAL_FLOW -> {
                double w = 0.9 * sp * (e.spin >= 0 ? 1 : -1), R = 0.9 * I;
                dx = Math.cos(w * t + ph) * R - Math.cos(ph) * R; dy = Math.sin(w * t + ph) * R - Math.sin(ph) * R;
                dz = 0.7 * sp * t; rz = Math.toDegrees(w * t) * 0.15; ry = Math.cos(w * t + ph) * 14 * I;
            }
            case WAVE_MOTION -> {
                dx = 0.55 * sp * t * (e.sx >= 0 ? -1 : 1) * 0.5 + Math.sin(t * 0.7 + ph) * 0.25 * I;
                dy = Math.sin(t * 1.8 + ph) * 0.45 * I; dz = 0.5 * sp * t; rz = Math.cos(t * 1.8 + ph) * 8 * I;
            }
            case ATMOSPHERIC -> {
                dy = 0.22 * sp * t + Math.sin(t * 0.5 + ph) * 0.12 * I;                    // rises slowly like mist
                dx = Math.sin(t * 0.35 + ph) * 0.45 * I; dz = 0.2 * sp * t;
                ry = Math.sin(t * 0.3 + ph) * 7 * I; sc = 1.05 + 0.05 * Math.sin(t * 0.6 + ph) * I;
            }
            case MINIMAL -> { dz = 0.08 * sp * t; }
            default -> { }
        }
        out[0] = dx; out[1] = dy; out[2] = dz; out[3] = rx; out[4] = ry; out[5] = rz; out[6] = sc;
    }

    /** Scale-free envelope: fade in, hold, fade out (also used when a line is pushed out early). */
    static float envelope(Entry e, LyricsConfig c) {
        double end = Math.min(e.life, e.killAt);
        double fi = Math.max(0.15, e.life * 0.10), fo = Math.max(0.35, e.life * 0.25);
        if (e.killAt != Double.MAX_VALUE) fo = Math.min(fo, 0.6);
        double a = Math.min(1.0, e.age / fi) * Math.min(1.0, Math.max(0.0, (end - e.age) / fo));
        return (float) (a * a * (3 - 2 * a));
    }

    public List<LyricsScene3D.Item> items(LyricsConfig c, LyricsScene3D.Cam cam, int curIdx) {
        List<LyricsScene3D.Item> out = new ArrayList<>(active.size());
        double[] camP = { cam.x(), cam.y(), cam.z() };
        double[] cf = LyricsScene3D.fwd(cam.yawDeg(), cam.pitchDeg()), cr = LyricsScene3D.right(cam.yawDeg()), cu = LyricsScene3D.up(cr, cf);
        double[] tr = new double[7];
        for (Entry e : active) {
            trajectory(c, e, tr);
            // local (right, up, toward player = -forward) in the spawn basis, or in the live view basis when "follow view"
            double[] F = c.flyFollowView ? cf : e.f, R = c.flyFollowView ? cr : e.r, U = c.flyFollowView ? cu : e.u;
            double bx, by, bz;
            if (c.flyFollowView) {
                double D = c.spawnDistance;
                bx = camP[0] + F[0] * D + R[0] * e.sx + U[0] * (c.spawnHeight + e.sy);
                by = camP[1] + F[1] * D + R[1] * e.sx + U[1] * (c.spawnHeight + e.sy);
                bz = camP[2] + F[2] * D + R[2] * e.sx + U[2] * (c.spawnHeight + e.sy);
            } else { bx = e.ox; by = e.oy; bz = e.oz; }
            double px = bx + R[0] * tr[0] + U[0] * tr[1] - F[0] * tr[2];
            double py = by + R[1] * tr[0] + U[1] * tr[1] - F[1] * tr[2];
            double pz = bz + R[2] * tr[0] + U[2] * tr[1] - F[2] * tr[2];
            double dist = Math.sqrt((px - camP[0]) * (px - camP[0]) + (py - camP[1]) * (py - camP[1]) + (pz - camP[2]) * (pz - camP[2]));

            double[] ez;
            switch (c.billboard) {
                case FACE_CAMERA -> ez = LyricsScene3D.norm(new double[] { camP[0] - px, camP[1] - py, camP[2] - pz });
                case YAW_ONLY -> ez = LyricsScene3D.norm(new double[] { camP[0] - px, 0, camP[2] - pz });
                default -> ez = LyricsScene3D.norm(new double[] { -e.f[0], 0, -e.f[2] });
            }
            if (LyricsScene3D.len(ez) < 0.5) ez = new double[] { -F[0], 0, -F[2] };
            double[] ex = LyricsScene3D.norm(LyricsScene3D.cross(new double[] { 0, 1, 0 }, ez));
            if (LyricsScene3D.len(ex) < 0.5) ex = R;
            double[] ey = LyricsScene3D.cross(ez, ex);
            double yaw = tr[4] + c.rotY, pit = tr[3] + c.rotX, roll = tr[5] + c.rotZ;
            ex = LyricsScene3D.rot(ex, ey, yaw); ez = LyricsScene3D.rot(ez, ey, yaw);
            ey = LyricsScene3D.rot(ey, ex, pit); ez = LyricsScene3D.rot(ez, ex, pit);
            ex = LyricsScene3D.rot(ex, ez, roll); ey = LyricsScene3D.rot(ey, ez, roll);

            LyricsScene3D.Item it = new LyricsScene3D.Item();
            it.line = e.line; it.current = e.line == curIdx; it.u = it.current ? 0f : -1f;
            float s = (float) (LyricsScene3D.PX * c.flyScale * c.scale3d * tr[6]);
            float nf = (float) Math.min(1.0, Math.max(0.0, (dist - c.nearLimit * 0.5) / (c.nearLimit * 0.5 + 0.001)))
                     * (float) Math.min(1.0, Math.max(0.0, (c.farLimit - dist) / Math.max(1.0, c.farLimit * 0.2)));
            it.alpha = envelope(e, c) * nf * c.textOpacity * (it.current ? 1f : Math.max(0.15f, c.prevOpacity + 0.25f));
            it.scale = s; it.sizeMul = 1f; it.dist = dist; it.px = px; it.py = py; it.pz = pz;
            float[] m = it.m;
            m[0] = (float) (ex[0] * s); m[1] = (float) (ex[1] * s); m[2] = (float) (ex[2] * s);
            m[3] = (float) (-ey[0] * s); m[4] = (float) (-ey[1] * s); m[5] = (float) (-ey[2] * s);
            m[6] = (float) (ez[0] * s); m[7] = (float) (ez[1] * s); m[8] = (float) (ez[2] * s);
            m[9] = (float) px; m[10] = (float) py; m[11] = (float) pz;
            if (it.alpha >= 0.01f) out.add(it);
        }
        return out;
    }
}
