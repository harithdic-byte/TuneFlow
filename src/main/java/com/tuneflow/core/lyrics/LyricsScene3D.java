package com.tuneflow.core.lyrics;

import java.util.ArrayList;
import java.util.List;

/**
 * World-space layout of the floating lyrics (pure math, no Minecraft types).
 *
 * Every line becomes an {@link Item} that carries a text-space to world-space transform:
 * text pixel (x right, y down, z toward the viewer) -> world position. The renderer applies that transform to the
 * text it draws, so the text is a real object in the world: it has a position, an orientation and a depth, and the
 * perspective comes from the game camera, not from a 2D trick.
 */
public final class LyricsScene3D {
    private LyricsScene3D() {}

    /** Blocks per text pixel at scale 1 (a 300 px line is about 5 blocks wide). */
    public static final float PX = 0.0165f;
    /** Reference distance at which distance scaling leaves the size unchanged. */
    public static final float REF_DIST = 3.4f;

    public record Cam(double x, double y, double z, float yawDeg, float pitchDeg) {}

    public static final class Item {
        public int line;            // lyric line index
        public float u;             // fractional slot relative to the current line (0 = current)
        public boolean current;
        public float[] m = new float[12];   // axisX(3) axisY(3) axisZ(3) translation(3); axes already include the scale
        public float scale;         // blocks per text pixel
        public float alpha;         // 0..1 (role fade * motion * distance fade)
        public float sizeMul;       // text size relative to the current line (config sizes)
        public double dist;         // distance to the camera
        public double px, py, pz;   // world position of the line centre
    }

    /** Smoothed anchor / camera-follow state. */
    public static final class State {
        boolean init, fixedSet;
        float sYaw, sPitch;
        double ax, ay, az; float fixedYaw0;
        public float spinDeg;
        int worldKey = Integer.MIN_VALUE;
        public void reanchor() { fixedSet = false; }
    }

    private static double[] fwd(float yawDeg, float pitchDeg) {
        double y = Math.toRadians(yawDeg), p = Math.toRadians(pitchDeg);
        return new double[] { -Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p) };
    }
    private static double[] right(float yawDeg) { double y = Math.toRadians(yawDeg); return new double[] { -Math.cos(y), 0, -Math.sin(y) }; }
    static double[] up(double[] r, double[] f) { return new double[] { r[1]*f[2]-r[2]*f[1], r[2]*f[0]-r[0]*f[2], r[0]*f[1]-r[1]*f[0] }; }
    private static double[] cross(double[] a, double[] b) { return new double[] { a[1]*b[2]-a[2]*b[1], a[2]*b[0]-a[0]*b[2], a[0]*b[1]-a[1]*b[0] }; }
    private static double len(double[] a) { return Math.sqrt(a[0]*a[0]+a[1]*a[1]+a[2]*a[2]); }
    private static double[] norm(double[] a) { double l = len(a); return l < 1e-9 ? new double[] {0,0,0} : new double[] { a[0]/l, a[1]/l, a[2]/l }; }
    private static double[] rot(double[] v, double[] k, double deg) {
        double a = Math.toRadians(deg), c = Math.cos(a), s = Math.sin(a), d = v[0]*k[0]+v[1]*k[1]+v[2]*k[2];
        double[] x = cross(k, v);
        return new double[] { v[0]*c + x[0]*s + k[0]*d*(1-c), v[1]*c + x[1]*s + k[1]*d*(1-c), v[2]*c + x[2]*s + k[2]*d*(1-c) };
    }
    private static float angDiff(float a, float b) { float d = (b - a) % 360f; if (d > 180) d -= 360; if (d < -180) d += 360; return d; }

    /** Layout of one slot: offsets in blocks (right, up, toward viewer), yaw in degrees. */
    private record Slot(float dx, float dy, float dz, float yaw) {}

    static Slot slot(LyricsConfig c, float u, float timeS) {
        float au = Math.abs(u);
        float sx = c.order == LyricsConfig.Dir.LEFT ? -1f : 1f;
        float sy = c.order == LyricsConfig.Dir.UP ? -1f : 1f;       // DOWN (default): next lines are below
        float sp = 0.42f * Math.max(0.3f, c.lineSpacing);
        float depth = c.depthSeparation * c.perspective;
        return switch (c.layout) {
            case VERTICAL -> new Slot(0, -u * sp * sy, -au * depth * 0.15f, 0);
            case HORIZONTAL -> new Slot(u * 1.9f * sx, 0, -au * depth * 0.4f, -u * 12f * c.perspective * sx);
            case CINEMATIC -> new Slot(0, -u * sp * 1.25f * sy, -au * depth * 0.9f, 0);
            case DEPTH_LAYERS -> new Slot(0, -u * sp * 0.45f * sy, -u * depth * 1.1f, 0);
            case CIRCULAR -> {
                float a = (float) Math.toRadians(u * 30f * c.perspective), r = 2.4f;
                yield new Slot((float) Math.sin(a) * r * sx, -au * 0.05f, (float) (Math.cos(a) - 1) * r, (float) -Math.toDegrees(a) * sx);
            }
            case WAVE -> new Slot(u * 0.35f * sx, -u * sp * sy + (float) Math.sin(u * 1.1 + timeS * 1.2) * 0.12f, (float) Math.cos(u * 0.9 + timeS) * 0.15f * depth, 0);
            case CUSTOM -> new Slot(u * c.customDx * sx, -u * c.customDy * sy, -u * c.customDz * depth, u * c.customYaw);
        };
    }

    /** Role fade: how visible a line at fractional slot u is (before edge fade and motion). */
    static float roleAlpha(LyricsConfig c, float u) {
        float au = Math.abs(u);
        boolean next = u > 0;
        float rel = next ? c.nextOpacity : c.prevOpacity;
        float fade = next ? c.nextFade : c.prevFade;
        int count = next ? c.nextLines : c.prevLines;
        float base = 1f + (rel - 1f) * Math.min(1f, au);
        if (au > 1f) base *= Math.max(0.15f, 1f - fade * 0.3f * (au - 1f));
        float edge = au > count ? Math.max(0f, 1f - (au - count)) : 1f;    // the line that leaves/enters the window fades
        return Math.max(0f, Math.min(1f, base * edge));
    }

    /**
     * Compute the visible lines.
     * @param curIdx current line (-1 before the first line), count = number of lyric lines
     * @param prog   karaoke progress of the current line
     * @param dt     real frame time in seconds (camera smoothing)
     */
    public static List<Item> build(LyricsConfig c, State st, Cam cam, LyricsAnim anim, int curIdx, int count, float prog, double dt, int worldKey) {
        List<Item> out = new ArrayList<>();
        if (count <= 0) return out;
        if (!(dt >= 0) || dt > 0.5) dt = 0;

        // ---- camera follow (soft lag)
        if (!st.init || st.worldKey != worldKey) { st.init = true; st.sYaw = cam.yawDeg(); st.sPitch = cam.pitchDeg(); st.fixedSet = false; st.worldKey = worldKey; }
        float k = c.followLag <= 0.001f ? 1f : (float) (1 - Math.exp(-dt / (c.followLag * 0.5)));
        if (dt == 0 && c.followLag > 0.001f) k = 0f;
        st.sYaw += angDiff(st.sYaw, cam.yawDeg()) * k;
        st.sPitch += (cam.pitchDeg() - st.sPitch) * k;
        st.sPitch = Math.max(-89f, Math.min(89f, st.sPitch));

        double[] camP = { cam.x(), cam.y(), cam.z() };
        double[] f = fwd(st.sYaw, st.sPitch), r = right(st.sYaw), u3 = up(r, f);
        double D = Math.max(c.nearLimit, Math.min(c.farLimit, c.distance)) + c.depthOffset;
        double[] anchor; float baseYaw;
        if (c.follow == LyricsConfig.Follow.WORLD_FIXED) {
            if (!st.fixedSet) {
                st.ax = camP[0] + f[0] * D + r[0] * c.hOffset + u3[0] * c.vOffset;
                st.ay = camP[1] + f[1] * D + r[1] * c.hOffset + u3[1] * c.vOffset;
                st.az = camP[2] + f[2] * D + r[2] * c.hOffset + u3[2] * c.vOffset;
                st.fixedYaw0 = cam.yawDeg(); st.fixedSet = true;
            }
            anchor = new double[] { st.ax + c.worldX, st.ay + c.worldY, st.az + c.worldZ };
            baseYaw = st.fixedYaw0;
            double dd = Math.sqrt(Math.pow(anchor[0]-camP[0],2)+Math.pow(anchor[1]-camP[1],2)+Math.pow(anchor[2]-camP[2],2));
            if (dd > c.farLimit) { st.fixedSet = false; }          // walked away: re-anchor in front of the player
        } else {
            anchor = new double[] { camP[0] + f[0] * D + r[0] * c.hOffset + u3[0] * c.vOffset,
                                    camP[1] + f[1] * D + r[1] * c.hOffset + u3[1] * c.vOffset,
                                    camP[2] + f[2] * D + r[2] * c.hOffset + u3[2] * c.vOffset };
            baseYaw = st.sYaw;
        }

        // ---- billboard basis (ez points toward the viewer)
        double[] ez;
        switch (c.billboard) {
            case FACE_CAMERA -> ez = norm(new double[] { camP[0] - anchor[0], camP[1] - anchor[1], camP[2] - anchor[2] });
            case YAW_ONLY -> ez = norm(new double[] { camP[0] - anchor[0], 0, camP[2] - anchor[2] });
            default -> { double a = Math.toRadians(baseYaw + c.fixedYaw); ez = new double[] { Math.sin(a), 0, -Math.cos(a) }; }
        }
        if (len(ez) < 0.5) { double a = Math.toRadians(baseYaw); ez = new double[] { Math.sin(a), 0, -Math.cos(a) }; }
        double[] wup = { 0, 1, 0 };
        double[] ex = norm(cross(wup, ez));
        if (len(ex) < 0.5) ex = norm(right(baseYaw));
        double[] ey = cross(ez, ex);

        // ---- user rotation + continuous spin of the whole block
        st.spinDeg += (c.rotDir == LyricsConfig.Spin.COUNTER ? -1 : 1) * c.rotSpeed * (float) anim.dtEff;
        st.spinDeg %= 360f;
        float yawTotal = c.rotY + st.spinDeg;
        if (c.billboard == LyricsConfig.Billboard.FIXED_WORLD) yawTotal += 0;    // fixedYaw already applied above
        ex = rot(ex, ey, yawTotal); ez = rot(ez, ey, yawTotal);
        ey = rot(ey, ex, c.rotX); ez = rot(ez, ex, c.rotX);
        ex = rot(ex, ez, c.rotZ); ey = rot(ey, ez, c.rotZ);

        float e = anim.eased(c);
        int from = curIdx - c.prevLines - 1, to = curIdx + c.nextLines + 1;
        for (int idx = Math.max(0, from); idx <= Math.min(count - 1, to); idx++) {
            boolean cur = idx == curIdx;
            float uu = (idx - curIdx) + (1f - e);
            if (curIdx < 0) uu = idx + 1 - e + (e < 1 ? 0 : 0);     // before the first line: all lines are "next"
            float ra = roleAlpha(c, uu);
            if (ra < 0.01f) continue;
            Slot sl = slot(c, uu, (float) anim.time);
            LyricsMotion.Mo mo = LyricsMotion.eval(c, anim, cur, uu, prog, idx * 0.9f);
            Item it = new Item();
            it.line = idx; it.u = uu; it.current = cur;

            double[] bx = ex, by = ey, bz = ez;
            double yaw = sl.yaw() + mo.ry;
            bx = rot(bx, by, yaw); bz = rot(bz, by, yaw);
            by = rot(by, bx, mo.rx); bz = rot(bz, bx, mo.rx);
            bx = rot(bx, bz, mo.rz); by = rot(by, bz, mo.rz);

            double ox = (sl.dx() + mo.dx) , oy = (sl.dy() + mo.dy), oz = (sl.dz() + mo.dz);
            double[] p = { anchor[0] + ex[0]*ox + ey[0]*oy + ez[0]*oz, anchor[1] + ex[1]*ox + ey[1]*oy + ez[1]*oz, anchor[2] + ex[2]*ox + ey[2]*oy + ez[2]*oz };
            double d = Math.sqrt(Math.pow(p[0]-camP[0],2)+Math.pow(p[1]-camP[1],2)+Math.pow(p[2]-camP[2],2));

            float sizeMul = 1f + ((uu > 0 ? c.nextSize : c.prevSize) / Math.max(0.1f, c.currentSize) - 1f) * Math.min(1f, Math.abs(uu));
            float ds = 1f - c.depthScale * 0.12f * Math.min(3f, Math.abs(uu));
            float dist = 1f + ((float) (d / REF_DIST) - 1f) * c.distanceScaling;
            float s = PX * c.scale3d * mo.sc * ds * dist;
            // near/far limits fade the text instead of popping it
            float nf = (float) Math.min(Math.max(0, (d - c.nearLimit * 0.5) / (c.nearLimit * 0.5 + 0.001)), 1)
                     * (float) Math.min(1, Math.max(0, (c.farLimit - d) / Math.max(1.0, c.farLimit * 0.2)));
            it.alpha = ra * mo.al * nf * c.textOpacity;
            it.scale = s; it.sizeMul = sizeMul; it.dist = d; it.px = p[0]; it.py = p[1]; it.pz = p[2];
            float[] m = it.m;
            m[0] = (float) (bx[0]*s); m[1] = (float) (bx[1]*s); m[2] = (float) (bx[2]*s);
            m[3] = (float) (-by[0]*s); m[4] = (float) (-by[1]*s); m[5] = (float) (-by[2]*s);     // text y is down
            m[6] = (float) (bz[0]*s); m[7] = (float) (bz[1]*s); m[8] = (float) (bz[2]*s);
            m[9] = (float) p[0]; m[10] = (float) p[1]; m[11] = (float) p[2];
            if (it.alpha >= 0.01f) out.add(it);
        }
        return out;
    }

    /** True if the item's text plane faces the camera (front side visible). */
    public static boolean facesCamera(Item it, Cam cam) {
        double[] nx = { it.m[0], it.m[1], it.m[2] }, ny = { it.m[3], it.m[4], it.m[5] };
        double[] n = cross(nx, ny);   // text normal (right x down = away from viewer for a viewer-facing item)
        double dot = n[0] * (it.px - cam.x()) + n[1] * (it.py - cam.y()) + n[2] * (it.pz - cam.z());
        return dot > 0;
    }
}
