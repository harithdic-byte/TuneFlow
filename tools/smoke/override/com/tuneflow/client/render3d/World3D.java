package com.tuneflow.client.render3d;

/** Smoke-test stand-in: the real 3D renderer needs live Minecraft render APIs. */
public final class World3D {
    public static boolean active() { return false; }
    public static boolean skyActive() { return false; }
    public static void register() { }
}
