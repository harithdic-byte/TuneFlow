package com.tuneflow.core.render3d;

/** Receives finished quads (4 vertices, counter-clockwise seen from outside) from an {@link Emitter}. */
public interface Sink {
    /**
     * @param p  12 floats: x0,y0,z0, x1,y1,z1, x2,y2,z2, x3,y3,z3 (already transformed; reused buffer, copy if kept)
     * @param nx,ny,nz unit face normal
     * @param glow true = draw unlit / emissive
     */
    void quad(float[] p, float nx, float ny, float nz, int argb, boolean glow);
}
