package com.tuneflow.core.render3d;

import java.util.Arrays;

/**
 * Small software rasteriser for the menu previews: takes the same 3D quads as the in-world renderer, rotates them with
 * an orbit camera the user drags, sorts them back-to-front and fills them as horizontal spans.
 */
public final class SoftRaster implements Sink {
    public interface Canvas { void span(int x0, int y, int x1, int argb); }

    private float[] v = new float[12 * 256];
    private float[] nrm = new float[3 * 256];
    private int[] col = new int[256];
    private boolean[] glow = new boolean[256];
    private int n;

    public int maxQuads = 6000;

    public void clear() { n = 0; }
    public int quads() { return n; }

    @Override
    public void quad(float[] p, float nx, float ny, float nz, int argb, boolean g) {
        if (n >= maxQuads) return;
        if (n == col.length) {
            v = Arrays.copyOf(v, v.length * 2); nrm = Arrays.copyOf(nrm, nrm.length * 2);
            col = Arrays.copyOf(col, col.length * 2); glow = Arrays.copyOf(glow, glow.length * 2);
        }
        System.arraycopy(p, 0, v, n * 12, 12);
        nrm[n * 3] = nx; nrm[n * 3 + 1] = ny; nrm[n * 3 + 2] = nz;
        col[n] = argb; glow[n] = g; n++;
    }

    /**
     * @param yaw,pitch orbit angles in degrees (yaw 0 = looking at the model's +Z side from the front)
     * @param scale pixels per block; (cx,cy) = screen position of model point (0, midY, 0)
     */
    public void render(Canvas cv, float yaw, float pitch, float scale, float cx, float cy, float midY, int clipX0, int clipY0, int clipX1, int clipY1) {
        if (n == 0) return;
        double ya = Math.toRadians(yaw), pa = Math.toRadians(pitch);
        float cyw = (float) Math.cos(ya), syw = (float) Math.sin(ya), cp = (float) Math.cos(pa), sp = (float) Math.sin(pa);
        // camera sits at +Z looking at -Z when yaw=0; rotate the model by yaw around Y then by pitch around X.
        float[] sx = new float[n * 4], sy = new float[n * 4];
        float[] depth = new float[n];
        float[] lit = new float[n];
        boolean[] show = new boolean[n];
        Integer[] order = new Integer[n];
        for (int q = 0; q < n; q++) {
            float dz = 0;
            for (int i = 0; i < 4; i++) {
                float x = v[q * 12 + i * 3], y = v[q * 12 + i * 3 + 1] - midY, z = v[q * 12 + i * 3 + 2];
                float x1 = x * cyw + z * syw, z1 = -x * syw + z * cyw;          // yaw
                float y2 = y * cp - z1 * sp, z2 = y * sp + z1 * cp;              // pitch
                sx[q * 4 + i] = cx + x1 * scale; sy[q * 4 + i] = cy - y2 * scale; dz += z2;
            }
            depth[q] = dz / 4f;
            float nx = nrm[q * 3], ny = nrm[q * 3 + 1], nz = nrm[q * 3 + 2];
            float nx1 = nx * cyw + nz * syw, nz1 = -nx * syw + nz * cyw;
            float ny2 = ny * cp - nz1 * sp, nz2 = ny * sp + nz1 * cp;
            boolean opaque = ((col[q] >>> 24) == 255) && !glow[q];
            show[q] = !opaque || nz2 > -0.02f;                                    // cull back faces of opaque geometry
            float l = 0.55f + 0.3f * ny2 + 0.2f * nx1 + 0.25f * Math.max(0, nz2);
            lit[q] = glow[q] ? 1.15f : Math.max(0.35f, Math.min(1.1f, l));
            order[q] = q;
        }
        Arrays.sort(order, (a, b) -> Float.compare(depth[a], depth[b]));
        for (int k = 0; k < n; k++) {
            int q = order[k];
            if (!show[q]) continue;
            int c = col[q];
            int a = c >>> 24;
            int r = Math.min(255, Math.round(((c >> 16) & 0xFF) * lit[q])), g = Math.min(255, Math.round(((c >> 8) & 0xFF) * lit[q])), b = Math.min(255, Math.round((c & 0xFF) * lit[q]));
            fill(cv, sx, sy, q * 4, (a << 24) | (r << 16) | (g << 8) | b, clipX0, clipY0, clipX1, clipY1);
        }
    }

    private static void fill(Canvas cv, float[] sx, float[] sy, int o, int argb, int cx0, int cy0, int cx1, int cy1) {
        float ymin = Math.min(Math.min(sy[o], sy[o + 1]), Math.min(sy[o + 2], sy[o + 3]));
        float ymax = Math.max(Math.max(sy[o], sy[o + 1]), Math.max(sy[o + 2], sy[o + 3]));
        int y0 = Math.max(cy0, (int) Math.floor(ymin)), y1 = Math.min(cy1 - 1, (int) Math.ceil(ymax));
        for (int y = y0; y <= y1; y++) {
            float yc = y + 0.5f, lo = Float.MAX_VALUE, hi = -Float.MAX_VALUE;
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) & 3;
                float ay = sy[o + i], by = sy[o + j];
                if ((ay <= yc && by > yc) || (by <= yc && ay > yc)) {
                    float x = sx[o + i] + (yc - ay) / (by - ay) * (sx[o + j] - sx[o + i]);
                    lo = Math.min(lo, x); hi = Math.max(hi, x);
                }
            }
            if (lo > hi) continue;
            int xa = Math.max(cx0, Math.round(lo)), xb = Math.min(cx1, Math.round(hi));
            if (xb > xa) cv.span(xa, y, xb, argb);
        }
    }
}
