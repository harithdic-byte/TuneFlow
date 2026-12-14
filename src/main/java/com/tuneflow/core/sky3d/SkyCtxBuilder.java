package com.tuneflow.core.sky3d;

import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyPreset;

/** Sky Configuration Manager: turns the saved settings + the world / music state into the per-frame {@link SkyCtx}. Pure. */
public final class SkyCtxBuilder {
    private SkyCtxBuilder() {}

    /**
     * Fills {@code c} (except {@code vis}, which the caller smooths) and returns the TARGET visibility 0..1.
     *
     * @param night       0 (day) .. 1 (night)
     * @param rain        0..1
     * @param viewBlocks  render distance in blocks
     * @param perfQuality detail level chosen by the performance governor (0..2) - used when the setting is "auto"
     */
    public static float fill(SkyCtx c, TuneFlowSettings s, SkyPreset p, int accent, int secondary, float beat, double clock,
                             float night, float rain, float viewBlocks, int perfQuality) {
        boolean custom = SkyPreset.CUSTOM_ID.equals(p.id);
        c.top = 0xFF000000 | (custom ? s.customTop : p.top);
        c.horizon = 0xFF000000 | (custom ? s.customHorizon : p.horizon);
        c.l1 = 0xFF000000 | (p.followAccent ? accent : custom ? s.customLight1 : p.light1);
        c.l2 = 0xFF000000 | (p.followAccent ? secondary : custom ? s.customLight2 : p.light2);
        c.t = clock * s.skySpeed;
        c.beat = s.skyPulse ? Math.max(0f, Math.min(1f, beat)) : 0f;
        c.R = Math.max(32f, Math.min(120f, viewBlocks * 0.45f));
        c.quality = s.skyQuality == 0 ? Math.max(0, Math.min(2, perfQuality)) : s.skyQuality - 1;
        c.starAmount = Math.max(0f, Math.min(1f, s.stars * p.stars));
        c.auroraAmount = Math.max(0f, Math.min(1f, s.aurora * p.aurora));
        String w = s.weather == TuneFlowSettings.SkyPresetWeather.PRESET
            ? (custom ? (s.customWeather == null ? "NONE" : s.customWeather.toUpperCase()) : p.weather.name())
            : s.weather.name();
        c.weather = w;
        c.weatherAmount = s.weatherAmount;
        float dayF = s.skyDay ? 1f : 0.06f + 0.94f * Math.max(0f, Math.min(1f, night));
        return Math.max(0f, Math.min(1f, (0.35f + 0.65f * s.skyStrength) * dayF * (1f - 0.8f * Math.max(0f, Math.min(1f, rain)))));
    }

    /** Anchor that follows the camera only when it has moved farther than {@code limit} blocks (so close objects show parallax). */
    public static void follow(double[] anchor, double camX, double camY, double camZ, double limit) {
        double dx = camX - anchor[0], dy = camY - anchor[1], dz = camZ - anchor[2];
        double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > limit) {
            double k = (d - limit) / d;
            anchor[0] += dx * k; anchor[1] += dy * k; anchor[2] += dz * k;
        }
    }
}
