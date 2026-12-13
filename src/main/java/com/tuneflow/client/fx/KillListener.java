package com.tuneflow.client.fx;

/** Receives real kill events (no Minecraft types, so it can be unit/smoke tested). */
public interface KillListener {
    /** (x,y,z) = feet position of the victim, height in blocks. */
    void onKill(int entityId, double x, double y, double z, float height, boolean player);
}
