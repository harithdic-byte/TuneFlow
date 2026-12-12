package com.tuneflow.client.world;

/** Smoke-test stand-in: no live world. */
public final class WorldBridge {
    public static final class View {
        public double cx, cy, cz, px, py, pz; public float yaw, pitch, fov, bodyYaw; public boolean firstPerson, front;
    }
    public static boolean view(View v, float t) { return false; }
    public static boolean previewPoint(double[] o) { return false; }
}
