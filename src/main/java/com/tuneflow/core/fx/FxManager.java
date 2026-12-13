package com.tuneflow.core.fx;

import java.util.ArrayList;
import java.util.List;

/** Active kill effects. Small bounded list; main thread only. */
public final class FxManager {
    public static final int MAX_ACTIVE = 6;
    public static final double LOST_FADE = 0.35;

    public static final class Instance {
        public KillEffect effect;
        public double x, y, z;
        public double start;
        public int seed;
        public float height = 1.8f;
        public int entityId = -1;      // victim being followed (-1 = fixed point, e.g. previews)
        public double lostAt = -1;     // time the victim disappeared (-1 = still there)
        public boolean anchoredToScreen; // preview: drawn at a fixed screen point instead of a world point
        public double age(double now) { return now - start; }
        /** 1 while the corpse exists, then fades to 0 over {@link FxManager#LOST_FADE} seconds once it is gone. */
        public float visibility(double now) {
            if (lostAt < 0) return 1f;
            return (float) Math.max(0, 1 - (now - lostAt) / LOST_FADE);
        }
        public float progress(double now, float speed) { return (float) Math.max(0, Math.min(1, age(now) / (effect.seconds / Math.max(0.1f, speed)))); }
    }

    private final List<Instance> active = new ArrayList<>();

    public Instance spawn(KillEffect e, double x, double y, double z, float height, double now, int seed) {
        if (active.size() >= MAX_ACTIVE) active.remove(0);
        Instance i = new Instance();
        i.effect = e; i.x = x; i.y = y; i.z = z; i.height = height; i.start = now; i.seed = seed;
        active.add(i);
        return i;
    }

    /** Spawns an effect that follows a live entity. */
    public Instance spawnFollowing(KillEffect e, int entityId, double x, double y, double z, float height, double now, int seed) {
        Instance i = spawn(e, x, y, z, height, now, seed);
        i.entityId = entityId;
        return i;
    }

    /**
     * Per-frame tracking update. {@code present} = the victim entity still exists in the world; then (x,y,z) is its
     * current (interpolated) position and the effect moves there. When it is gone the effect keeps its last position,
     * starts fading and is pruned, so nothing is left hanging in the air.
     */
    public void follow(Instance i, boolean present, double x, double y, double z, double now) {
        if (i.entityId < 0) return;
        if (present) { i.x = x; i.y = y; i.z = z; i.lostAt = -1; }
        else if (i.lostAt < 0) i.lostAt = now;
    }

    public void prune(double now, float speed) {
        active.removeIf(i -> (i.progress(now, speed) >= 1f && i.age(now) > 0) || i.visibility(now) <= 0f);
    }

    public List<Instance> list() { return active; }
    public void clear() { active.clear(); }
}
