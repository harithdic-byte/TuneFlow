package com.tuneflow.core.fx;

import java.util.ArrayList;
import java.util.List;

/** Active kill effects. Small bounded list; main thread only. */
public final class FxManager {
    public static final int MAX_ACTIVE = 6;

    public static final class Instance {
        public KillEffect effect;
        public double x, y, z;
        public double start;
        public int seed;
        public float height = 1.8f;
        public boolean anchoredToScreen; // preview: drawn at a fixed screen point instead of a world point
        public double age(double now) { return now - start; }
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

    public void prune(double now, float speed) {
        active.removeIf(i -> i.progress(now, speed) >= 1f && i.age(now) > 0);
    }

    public List<Instance> list() { return active; }
    public void clear() { active.clear(); }
}
