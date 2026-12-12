package com.tuneflow.core.hud;

/**
 * Decorative spectrum bars. NOT real audio analysis: the phone bridge exposes no audio data, so the
 * bars are smooth deterministic motion that rises while playing and settles when paused.
 */
public final class Equalizer {
    private final float[] bars;
    private final float[] phase1;
    private final float[] phase2;
    private float energy;     // 0..1, overall "loudness" envelope
    private float beat;       // 0..1, slow pulse for sky effects

    public Equalizer(int count) {
        bars = new float[count];
        phase1 = new float[count];
        phase2 = new float[count];
        for (int i = 0; i < count; i++) {
            phase1[i] = (i * 1.913f) % 6.283f;
            phase2[i] = (i * 0.737f + 1.1f) % 6.283f;
        }
    }

    public void update(float dt, boolean playing, double seconds) {
        dt = Math.min(Math.max(dt, 0f), 0.1f);
        energy += ((playing ? 1f : 0f) - energy) * (1f - (float) Math.exp(-(playing ? 4f : 7f) * dt));
        for (int i = 0; i < bars.length; i++) {
            double f1 = 2.1 + i * 0.37, f2 = 3.7 + i * 0.23;
            float n = 0.5f + 0.5f * (float) (Math.sin(seconds * f1 + phase1[i]) * Math.sin(seconds * f2 + phase2[i]));
            float target = 0.10f + energy * (0.12f + 0.78f * n);
            float rate = target > bars[i] ? 22f : 9f; // snappy attack, soft release
            bars[i] += (target - bars[i]) * (1f - (float) Math.exp(-rate * dt));
        }
        double b = 0.5 + 0.5 * Math.sin(seconds * 6.6) * Math.sin(seconds * 1.9 + 0.7);
        float bt = (float) (b * b) * energy;
        beat += (bt - beat) * (1f - (float) Math.exp(-(bt > beat ? 16f : 5f) * dt));
    }

    public int count() { return bars.length; }
    public float bar(int i) { return bars[i]; }
    public float energy() { return energy; }
    public float beat() { return beat; }
}
