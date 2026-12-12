package com.tuneflow.core.sky;

import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;

import java.util.SplittableRandom;

/**
 * Computes everything the sky effects need (night amount, how much sky the player is looking at,
 * aurora ribbons, star twinkle, fog tint). Pure maths; the renderer only draws what this says.
 */
public final class SkyModel {
    public static final int MAX_BANDS = 4;
    public static final int STAR_POOL = 80;

    public static final class Band {
        public float x;        // 0..1 centre across the screen
        public float width;    // 0..1 fraction of the screen width
        public float alpha;    // 0..1
        public int color;      // opaque RGB
    }

    public static final class State {
        public float night;          // 0 day .. 1 deep night
        public float look;           // 0..1 smoothed "camera points at the sky" (independent of effects toggles)
        public float strength;       // overall overlay visibility (look-up * sky-visible * weather)
        public float starAlpha;      // 0..1
        public int starCount;
        public int bandCount;
        public final Band[] bands = new Band[MAX_BANDS];
        public float pulse;          // 0..1 beat pulse used for glow
        public float scene;          // 0..1 strength of the preset scene layer (SkyScene)
        public int light1, light2;   // resolved opaque RGB lights of the active preset
        public SkyPreset preset = SkyPreset.at(0);
        public State() { for (int i = 0; i < MAX_BANDS; i++) bands[i] = new Band(); }
    }

    // Stars are fixed in "sky space" so they drift naturally when the camera turns.
    public final float[] starU = new float[STAR_POOL];   // 0..1 horizontal (wraps with yaw)
    public final float[] starV = new float[STAR_POOL];   // 0..1 vertical (0 = zenith side)
    public final float[] starPhase = new float[STAR_POOL];
    public final float[] starSpeed = new float[STAR_POOL];
    public final int[] starSize = new int[STAR_POOL];

    private float lookSm;
    private float visSm;
    private float tintMix;
    private final State state = new State();

    public SkyModel() {
        SplittableRandom r = new SplittableRandom(0x7F3A9C11L);
        for (int i = 0; i < STAR_POOL; i++) {
            starU[i] = r.nextFloat();
            starV[i] = r.nextFloat();
            starPhase[i] = r.nextFloat() * 6.283f;
            starSpeed[i] = 0.6f + r.nextFloat() * 2.2f;
            starSize[i] = r.nextInt(8) == 0 ? 2 : 1;
        }
    }

    /** 0 in daylight, 1 at night; smooth through dusk/dawn. {@code timeOfDay} is Minecraft ticks. */
    public static float night(long timeOfDay) {
        float t = (float) (Math.floorMod(timeOfDay, 24000L) / 24000.0);
        float h = (float) Math.cos(2.0 * Math.PI * (t - 0.25)); // +1 noon (6000), -1 midnight (18000)
        return Easing.smoothstep(0.12f, -0.30f, h);
    }

    /** How "up" the camera points. Minecraft pitch: -90 = straight up, +90 = straight down. */
    public static float lookUp(float pitchDeg) {
        return Easing.smoothstep(-8f, -42f, pitchDeg);
    }

    public State update(float dt, long timeOfDay, float rain, float pitchDeg, boolean skyVisible,
                        int accent, int secondary, float beat, double seconds,
                        TuneFlowSettings s, PerfGovernor.Level perf) {
        dt = Math.min(Math.max(dt, 0f), 0.25f);
        float night = night(timeOfDay);
        lookSm = Easing.damp(lookSm, lookUp(pitchDeg), 7f, dt);
        visSm = Easing.damp(visSm, skyVisible ? 1f : 0f, 3.5f, dt);
        float weather = 1f - 0.85f * Math.max(0f, Math.min(1f, rain));

        boolean on = s.skyEffects && perf.skyOverlay;
        SkyPreset pre = SkyPreset.byId(s.skyPreset);
        boolean custom = SkyPreset.CUSTOM_ID.equals(pre.id);
        float lookEff = s.skyEverywhere ? Math.max(lookSm, 0.35f) : lookSm;
        float visEff = s.skyEverywhere ? Math.max(visSm, 0.6f) : visSm;
        float strength = on ? lookEff * visEff * weather : 0f;
        float pulse = s.skyPulse ? beat : 0f;

        State st = state;
        st.night = night;
        st.look = lookSm * visSm * weather;
        st.strength = strength;
        st.pulse = pulse;

        float dayF = s.skyDay ? 1f : (0.12f + 0.88f * night);
        st.preset = pre;
        st.scene = Math.min(1f, strength * s.skyStrength * dayF);
        st.light1 = Argb.opaque(pre.followAccent ? accent : (custom ? s.customLight1 : pre.light1));
        st.light2 = Argb.opaque(pre.followAccent ? secondary : (custom ? s.customLight2 : pre.light2));
        accent = st.light1; secondary = st.light2;

        float starAmt = s.stars * pre.stars;
        st.starAlpha = starAmt * night * strength;
        st.starCount = Math.round(Math.min(STAR_POOL, perf.maxStars) * Math.max(0.25f, starAmt));
        if (starAmt <= 0.01f) st.starCount = 0;

        float auroraAmt = s.aurora * pre.aurora * night * strength;
        st.bandCount = auroraAmt > 0.01f ? MAX_BANDS : 0;
        for (int i = 0; i < st.bandCount; i++) {
            Band b = st.bands[i];
            double ph = seconds * (0.045 + 0.012 * i) + i * 1.7;
            b.x = 0.5f + 0.34f * (float) Math.sin(ph) + 0.06f * (float) Math.sin(seconds * 0.31 + i);
            b.width = 0.20f + 0.07f * (float) Math.sin(seconds * 0.11 + i * 2.1) + 0.05f * i;
            float shimmer = 0.62f + 0.38f * (float) Math.sin(seconds * (0.35 + 0.09 * i) + i * 0.9);
            b.alpha = Math.min(0.55f, auroraAmt * 0.38f * shimmer * (1f + 0.55f * pulse));
            b.color = Argb.opaque(Argb.lerp(accent, secondary, i / (float) (MAX_BANDS - 1)));
        }

        // Fog / horizon tint (consumed by the mixin through SkyTint). Stronger at night.
        float tintTarget = on ? s.skyTint * (0.22f + 0.78f * night) * (1f - 0.6f * Math.max(0f, Math.min(1f, rain))) : 0f;
        tintMix = Easing.damp(tintMix, tintTarget, 2.5f, dt);
        int tone = Argb.mulRgb(Argb.lerp(accent, secondary, 0.35f), 0.55f + 0.30f * (1f - night));
        SkyTint.r = Argb.r(tone) / 255f;
        SkyTint.g = Argb.g(tone) / 255f;
        SkyTint.b = Argb.b(tone) / 255f;
        SkyTint.mix = Math.min(0.85f, tintMix);
        return st;
    }

    public void disable() { SkyTint.mix = 0f; tintMix = 0f; }
}
