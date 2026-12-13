package com.tuneflow.core.render3d;

/**
 * Tiny 3D modelling helper: a transform stack (translate / rotate / scale) plus primitives (box, sphere, line,
 * diamond) that turn into quads on a {@link Sink}. Pure Java, so the same model code drives the in-world
 * renderer, the menu's software preview and the unit tests.
 * Conventions: +Y up, model +Z = "forward", yaw rotation {@link #rotY} is counter-clockwise seen from above.
 */
public final class Emitter {
    private static final int MAX_DEPTH = 24;
    private final float[][] stack = new float[MAX_DEPTH][12]; // 3x3 rotation/scale (row-major) + translation
    private int top;
    private final Sink sink;
    private float alpha = 1f;
    private boolean glowAll;
    private final float[] q = new float[12];
    private final float[] tmp = new float[12];

    public int quads;

    public Emitter(Sink sink) {
        this.sink = sink;
        identity(stack[0]);
    }

    private static void identity(float[] m) {
        java.util.Arrays.fill(m, 0f);
        m[0] = m[4] = m[8] = 1f;
    }

    /** Multiplies the alpha of everything emitted afterwards (0..1). */
    public Emitter alpha(float a) { this.alpha = Math.max(0f, Math.min(1f, a)); return this; }
    public float alpha() { return alpha; }
    /** Forces all following primitives into the glow (emissive) pass. */
    public Emitter glowAll(boolean g) { this.glowAll = g; return this; }

    // ------------------------------------------------------------------ transform stack

    public Emitter push() {
        if (top + 1 >= MAX_DEPTH) throw new IllegalStateException("Emitter stack overflow");
        System.arraycopy(stack[top], 0, stack[top + 1], 0, 12);
        top++;
        return this;
    }

    public Emitter pop() {
        if (top == 0) throw new IllegalStateException("Emitter stack underflow");
        top--;
        return this;
    }

    public int depth() { return top; }

    public Emitter translate(float x, float y, float z) {
        float[] m = stack[top];
        m[9] += m[0] * x + m[1] * y + m[2] * z;
        m[10] += m[3] * x + m[4] * y + m[5] * z;
        m[11] += m[6] * x + m[7] * y + m[8] * z;
        return this;
    }

    public Emitter scale(float sx, float sy, float sz) {
        float[] m = stack[top];
        m[0] *= sx; m[3] *= sx; m[6] *= sx;
        m[1] *= sy; m[4] *= sy; m[7] *= sy;
        m[2] *= sz; m[5] *= sz; m[8] *= sz;
        return this;
    }

    public Emitter scale(float s) { return scale(s, s, s); }

    private void mulRight(float a00, float a01, float a02, float a10, float a11, float a12, float a20, float a21, float a22) {
        float[] m = stack[top];
        for (int r = 0; r < 3; r++) {
            float m0 = m[r * 3], m1 = m[r * 3 + 1], m2 = m[r * 3 + 2];
            m[r * 3] = m0 * a00 + m1 * a10 + m2 * a20;
            m[r * 3 + 1] = m0 * a01 + m1 * a11 + m2 * a21;
            m[r * 3 + 2] = m0 * a02 + m1 * a12 + m2 * a22;
        }
    }

    public Emitter rotX(float deg) {
        double a = Math.toRadians(deg); float c = (float) Math.cos(a), s = (float) Math.sin(a);
        mulRight(1, 0, 0, 0, c, -s, 0, s, c);
        return this;
    }

    public Emitter rotY(float deg) {
        double a = Math.toRadians(deg); float c = (float) Math.cos(a), s = (float) Math.sin(a);
        mulRight(c, 0, s, 0, 1, 0, -s, 0, c);
        return this;
    }

    public Emitter rotZ(float deg) {
        double a = Math.toRadians(deg); float c = (float) Math.cos(a), s = (float) Math.sin(a);
        mulRight(c, -s, 0, s, c, 0, 0, 0, 1);
        return this;
    }

    /** Transforms a local point to the current output space (used by tests and look-at helpers). */
    public void apply(float x, float y, float z, float[] out) {
        float[] m = stack[top];
        out[0] = m[0] * x + m[1] * y + m[2] * z + m[9];
        out[1] = m[3] * x + m[4] * y + m[5] * z + m[10];
        out[2] = m[6] * x + m[7] * y + m[8] * z + m[11];
    }

    // ------------------------------------------------------------------ output

    private void emit(float[] local, float nx, float ny, float nz, int argb, boolean glow) {
        float[] m = stack[top];
        for (int i = 0; i < 4; i++) {
            float x = local[i * 3], y = local[i * 3 + 1], z = local[i * 3 + 2];
            q[i * 3] = m[0] * x + m[1] * y + m[2] * z + m[9];
            q[i * 3 + 1] = m[3] * x + m[4] * y + m[5] * z + m[10];
            q[i * 3 + 2] = m[6] * x + m[7] * y + m[8] * z + m[11];
        }
        float wx = m[0] * nx + m[1] * ny + m[2] * nz, wy = m[3] * nx + m[4] * ny + m[5] * nz, wz = m[6] * nx + m[7] * ny + m[8] * nz;
        float len = (float) Math.sqrt(wx * wx + wy * wy + wz * wz);
        if (len < 1e-6f) return;
        int a = Math.round(((argb >>> 24) & 0xFF) * alpha);
        if (a <= 0) return;
        quads++;
        sink.quad(q, wx / len, wy / len, wz / len, (a << 24) | (argb & 0xFFFFFF), glow || glowAll);
    }

    private void face(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                      float x3, float y3, float z3, float nx, float ny, float nz, int argb, boolean glow) {
        float[] t = tmp;
        t[0] = x0; t[1] = y0; t[2] = z0; t[3] = x1; t[4] = y1; t[5] = z1;
        t[6] = x2; t[7] = y2; t[8] = z2; t[9] = x3; t[10] = y3; t[11] = z3;
        emit(t, nx, ny, nz, argb, glow);
    }

    /** Axis-aligned box centred on (cx,cy,cz) in the current local space, sizes sx,sy,sz. */
    public Emitter box(float cx, float cy, float cz, float sx, float sy, float sz, int argb, boolean glow) {
        float x = sx / 2, y = sy / 2, z = sz / 2;
        float x0 = cx - x, x1 = cx + x, y0 = cy - y, y1 = cy + y, z0 = cz - z, z1 = cz + z;
        face(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, argb, glow);
        face(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, argb, glow);
        face(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, argb, glow);
        face(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, argb, glow);
        face(x1, y1, z0, x0, y1, z0, x0, y1, z1, x1, y1, z1, 0, 1, 0, argb, glow);
        face(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, 0, -1, 0, argb, glow);
        return this;
    }

    public Emitter box(float cx, float cy, float cz, float sx, float sy, float sz, int argb) { return box(cx, cy, cz, sx, sy, sz, argb, false); }

    /** Flat quad from four local points (counter-clockwise seen from the side the normal points to). */
    public Emitter quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                        float x3, float y3, float z3, int argb, boolean glow) {
        float ux = x1 - x0, uy = y1 - y0, uz = z1 - z0, vx = x3 - x0, vy = y3 - y0, vz = z3 - z0;
        float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (l < 1e-9f) return this;
        face(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, nx / l, ny / l, nz / l, argb, glow);
        return this;
    }

    /** Square facing +Z (towards the viewer in a camera-aligned frame), centred, half-size h. */
    public Emitter sq(float cx, float cy, float cz, float h, int argb, boolean glow) {
        return quad(cx - h, cy - h, cz, cx + h, cy - h, cz, cx + h, cy + h, cz, cx - h, cy + h, cz, argb, glow);
    }

    /** Cube-like "voxel" shortcut: centred cube of side s. */
    public Emitter cube(float cx, float cy, float cz, float s, int argb, boolean glow) { return box(cx, cy, cz, s, s, s, argb, glow); }

    /** Thick segment between two local points (a box stretched along the segment). */
    public Emitter line(float x1, float y1, float z1, float x2, float y2, float z2, float th, int argb, boolean glow) {
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-5f) return this;
        push();
        translate((x1 + x2) / 2, (y1 + y2) / 2, (z1 + z2) / 2);
        float yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
        float pitch = (float) Math.toDegrees(Math.asin(Math.max(-1f, Math.min(1f, -dy / len))));
        rotY(yaw);
        rotX(pitch);
        box(0, 0, 0, th, th, len, argb, glow);
        pop();
        return this;
    }

    /** Low-poly sphere at the local origin. */
    public Emitter sphere(float r, int lat, int lon, int argb, boolean glow) {
        lat = Math.max(2, lat); lon = Math.max(3, lon);
        float[] t = tmp;
        for (int i = 0; i < lat; i++) {
            double t0 = Math.PI * i / lat - Math.PI / 2, t1 = Math.PI * (i + 1) / lat - Math.PI / 2;
            for (int j = 0; j < lon; j++) {
                double p0 = 2 * Math.PI * j / lon, p1 = 2 * Math.PI * (j + 1) / lon;
                // counter-clockwise seen from outside: bottom-left, bottom-right, top-right, top-left with phi increasing to the right
                put(t, 0, r, t0, p1); put(t, 1, r, t0, p0); put(t, 2, r, t1, p0); put(t, 3, r, t1, p1);
                double mt = (t0 + t1) / 2, mp = (p0 + p1) / 2;
                emit(t, (float) (Math.cos(mt) * Math.cos(mp)), (float) Math.sin(mt), (float) (Math.cos(mt) * Math.sin(mp)), argb, glow);
            }
        }
        return this;
    }

    private static void put(float[] t, int i, float r, double lat, double lon) {
        t[i * 3] = (float) (r * Math.cos(lat) * Math.cos(lon));
        t[i * 3 + 1] = (float) (r * Math.sin(lat));
        t[i * 3 + 2] = (float) (r * Math.cos(lat) * Math.sin(lon));
    }

    /** Octahedron ("crystal / diamond") with half extents hx,hy,hz at the local origin. */
    public Emitter diamond(float hx, float hy, float hz, int argb, boolean glow) {
        float[] t = tmp;
        float[][] e = { { hx, 0, 0 }, { 0, 0, hz }, { -hx, 0, 0 }, { 0, 0, -hz } };
        for (int s = -1; s <= 1; s += 2) {
            for (int k = 0; k < 4; k++) {
                float[] a = e[k], b = e[(k + 1) % 4];
                float[] apex = { 0, s * hy, 0 };
                // triangle as a degenerate quad (apex repeated). Order so the normal points outwards.
                if (s > 0) { set(t, 0, a); set(t, 1, b); set(t, 2, apex); set(t, 3, apex); }
                else { set(t, 0, b); set(t, 1, a); set(t, 2, apex); set(t, 3, apex); }
                float ux = t[3] - t[0], uy = t[4] - t[1], uz = t[5] - t[2], vx = t[6] - t[0], vy = t[7] - t[1], vz = t[8] - t[2];
                float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
                float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (l > 1e-6f) emit(t, nx / l, ny / l, nz / l, argb, glow);
            }
        }
        return this;
    }

    private static void set(float[] t, int i, float[] v) { t[i * 3] = v[0]; t[i * 3 + 1] = v[1]; t[i * 3 + 2] = v[2]; }
}
