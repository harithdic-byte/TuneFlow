package com.tuneflow.core.anim;

/** Damped spring. Sub-stepped so large frame gaps (lag spikes) never explode. */
public final class Spring {
    public float value;
    public float velocity;
    public float target;
    private final float stiffness;
    private final float damping;

    public Spring(float initial, float stiffness, float damping) {
        this.value = initial;
        this.target = initial;
        this.stiffness = stiffness;
        this.damping = damping;
    }

    /** Critically damped spring: fastest approach without overshoot. */
    public static Spring critical(float initial, float stiffness) {
        return new Spring(initial, stiffness, 2f * (float) Math.sqrt(stiffness));
    }

    /** Slightly under-damped (a soft, premium settle). ratio 0.6-0.85. */
    public static Spring soft(float initial, float stiffness, float dampingRatio) {
        return new Spring(initial, stiffness, 2f * dampingRatio * (float) Math.sqrt(stiffness));
    }

    public void update(float dt) {
        float remaining = Math.min(Math.max(dt, 0f), 0.1f);
        final float h0 = 1f / 240f;
        while (remaining > 1e-6f) {
            float h = Math.min(remaining, h0);
            float accel = stiffness * (target - value) - damping * velocity;
            velocity += accel * h;
            value += velocity * h;
            remaining -= h;
        }
    }

    public void snap(float v) { value = v; target = v; velocity = 0f; }

    public boolean settled() {
        return Math.abs(target - value) < 0.0005f && Math.abs(velocity) < 0.002f;
    }
}
