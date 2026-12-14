package com.tuneflow.core.sky3d;

import com.tuneflow.core.sky.SkyPreset;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Sky Preset Manager (pure): maps every {@link SkyPreset} id to its own {@link SkyScene3D}. A new look = one new scene +
 * one {@code reg(...)} line; nothing else changes. Unknown ids (e.g. "custom") fall back by their layer type, so there
 * is no preset that is drawn flat.
 */
public final class SkyScenes {
    private SkyScenes() {}

    private static final Map<String, SkyScene3D> BY_ID = new LinkedHashMap<>();

    private static void reg(SkyScene3D s) { BY_ID.put(s.id(), s); }

    static {
        reg(AirScenes.aurora("music"));
        reg(AirScenes.aurora("polar"));
        reg(AirScenes.aurora("violet_aurora"));
        reg(AirScenes.aurora("custom"));
        reg(SpaceScenes.STARRY);
        reg(AirScenes.SAKURA);
        reg(AirScenes.GOLDEN_HOUR);
        reg(AirScenes.BLOOD_MOON);
        reg(AirScenes.cloudy("storm", 0.45f, 1.0f, false, true));
        reg(AirScenes.cloudy("rain", 0.42f, 0.9f, false, false));
        reg(AirScenes.cloudy("winter", 0.40f, 0.8f, true, false));
        reg(UrbanScenes.SYNTHWAVE);
        reg(UrbanScenes.NEON_CITY);
        reg(UrbanScenes.MATRIX);
        reg(UrbanScenes.INFERNO);
        reg(FantasyScenes.PRISM);
        reg(SpaceScenes.PULSAR);
        reg(SpaceScenes.GALAXY);
        reg(BlackHoleScene.SCENE);
        reg(SpaceScenes.GIANT_PLANET);
        reg(SpaceScenes.METEORS);
        reg(SpaceScenes.WARP);
        reg(FantasyScenes.FIREWORKS);
        reg(FantasyScenes.BIOLUME);
        reg(UrbanScenes.HOLOGRID);
        reg(FantasyScenes.SILK);
        reg(FantasyScenes.RIFT);
        reg(SpaceScenes.TWIN_SUNS);
        reg(SpaceScenes.SUPERNOVA);
        reg(FantasyScenes.CRYSTAL);
        reg(FantasyScenes.PLASMA);
        reg(FantasyScenes.KALEIDO);
        reg(FantasyScenes.WATERCOLOR);
        reg(FantasyScenes.LIGHT_PILLARS);
    }

    public static SkyScene3D byId(String id) { return BY_ID.get(id); }

    public static boolean has(String id) { return BY_ID.containsKey(id); }

    /** Scene for a preset; never null (custom / unknown ids get the aurora scene tinted with the preset colours). */
    public static SkyScene3D forPreset(SkyPreset p) {
        SkyScene3D s = BY_ID.get(p.id);
        return s != null ? s : BY_ID.get("custom");
    }

    public static java.util.Collection<SkyScene3D> all() { return java.util.Collections.unmodifiableCollection(BY_ID.values()); }
}
