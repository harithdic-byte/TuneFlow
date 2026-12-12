package com.tuneflow.core.sky;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Catalogue of TuneFlow sky looks. Each preset is pure data (colours + which procedural layers to draw);
 * {@code client.hud.SkyScene} turns the data into pixels. All looks are original procedural designs.
 */
public final class SkyPreset {

    /** Procedural layer a preset is built around. */
    public enum Layer {
        NONE, AURORA, BEAMS, MOON, ECLIPSE, RETRO_SUN, PLANET, RINGED_PLANET, METEORS, WARP, FIREFLIES,
        CODE_RAIN, LAVA, FIREWORKS, ORBS, GRID, VORTEX, CLOUDS, SILK, PULSAR, RIFT, TWIN_SUNS, SUPERNOVA,
        CITY, SHARDS, PLASMA, KALEIDO, GALAXY, WATERCOLOR, PRISM
    }

    public enum Weather { NONE, RAIN, SNOW, EMBERS, PETALS }

    public static final String CUSTOM_ID = "custom";

    public final String id;
    public final String name;
    public final String desc;
    /** Opaque RGB colours: top of sky, horizon, two accent lights. */
    public final int top, horizon, light1, light2;
    public final float stars;      // star density multiplier 0..1
    public final float aurora;     // aurora curtain multiplier 0..1
    public final Layer layer;
    public final Weather weather;
    public final boolean lightning;
    /** If true the preset uses the album accent colours for its lights instead of its own. */
    public final boolean followAccent;

    private SkyPreset(String id, String name, String desc, int top, int horizon, int l1, int l2,
                      float stars, float aurora, Layer layer, Weather weather, boolean lightning, boolean followAccent) {
        this.id = id; this.name = name; this.desc = desc;
        this.top = top & 0xFFFFFF; this.horizon = horizon & 0xFFFFFF;
        this.light1 = l1 & 0xFFFFFF; this.light2 = l2 & 0xFFFFFF;
        this.stars = stars; this.aurora = aurora; this.layer = layer; this.weather = weather;
        this.lightning = lightning; this.followAccent = followAccent;
    }

    private static final List<SkyPreset> ALL = new ArrayList<>();

    private static SkyPreset add(String id, String name, String desc, int top, int hor, int l1, int l2,
                                 float stars, float aurora, Layer layer, Weather w) {
        SkyPreset p = new SkyPreset(id, name, desc, top, hor, l1, l2, stars, aurora, layer, w, false, false);
        ALL.add(p);
        return p;
    }

    static {
        ALL.add(new SkyPreset("music", "Music (album colours)", "Stars and aurora tinted by the current album art.",
            0x070B1A, 0x1B2A4A, 0x27D9E8, 0x9B7BFF, 0.7f, 0.6f, Layer.AURORA, Weather.NONE, false, true));
        add("starry", "Starry night", "A clear night: many stars, a moon and shooting stars.", 0x050816, 0x16224A, 0xDCE8FF, 0x9FB8FF, 1f, 0f, Layer.MOON, Weather.NONE);
        add("polar", "Polar lights", "Green and teal aurora curtains over a snowy night.", 0x04101A, 0x0F3A3A, 0x3CFFB0, 0x2AA8FF, 0.7f, 1f, Layer.AURORA, Weather.SNOW);
        add("violet_aurora", "Violet aurora", "Violet and pink curtains of light.", 0x0B0620, 0x2A1450, 0xB56CFF, 0xFF6CD0, 0.7f, 1f, Layer.AURORA, Weather.NONE);
        add("sakura", "Sakura dusk", "Pink dusk with drifting blossom petals.", 0x2A1030, 0xE88AA8, 0xFFB7D0, 0xFFE0EC, 0.2f, 0f, Layer.CLOUDS, Weather.PETALS);
        add("golden_hour", "Golden hour", "Warm evening glow with fireflies.", 0x2B1A2E, 0xF2A24B, 0xFFD27A, 0xFF8A4B, 0.1f, 0f, Layer.FIREFLIES, Weather.NONE);
        add("blood_moon", "Blood moon", "A dark eclipse disc, red clouds, rising embers.", 0x1A0508, 0x5A0F18, 0xFF3A3A, 0xFF8A3A, 0.3f, 0f, Layer.ECLIPSE, Weather.EMBERS);
        add("storm", "Thunderstorm", "Dark clouds, rain and lightning flashes.", 0x0A0D14, 0x242C3A, 0xBFD6FF, 0x7F9CFF, 0f, 0f, Layer.CLOUDS, Weather.RAIN);
        ALL.set(ALL.size() - 1, new SkyPreset("storm", "Thunderstorm", "Dark clouds, rain and lightning flashes.",
            0x0A0D14, 0x242C3A, 0xBFD6FF, 0x7F9CFF, 0f, 0f, Layer.CLOUDS, Weather.RAIN, true, false));
        add("rain", "Calm rain", "A quiet rainy night.", 0x0B1220, 0x2A3A52, 0x8FB4E8, 0x5E86C4, 0.1f, 0f, Layer.CLOUDS, Weather.RAIN);
        add("winter", "Winter morning", "Pale blue sky and gentle snow.", 0x5A7FA8, 0xDCE9F5, 0xFFFFFF, 0xCFE4FF, 0f, 0f, Layer.CLOUDS, Weather.SNOW);
        add("synthwave", "Synthwave", "A striped retro sun over a pink horizon.", 0x12062B, 0xFF4FA3, 0xFF9A3C, 0xFF3C9A, 0.6f, 0f, Layer.RETRO_SUN, Weather.NONE);
        add("neon_city", "Neon city", "City neon, searchlights and rain.", 0x07061A, 0x2A1560, 0xFF3CC8, 0x3CE8FF, 0.2f, 0f, Layer.CITY, Weather.RAIN);
        add("matrix", "Code rain", "Green characters falling in columns.", 0x00070A, 0x03180F, 0x3CFF7A, 0xB4FFD0, 0f, 0f, Layer.CODE_RAIN, Weather.NONE);
        add("inferno", "Inferno", "Glowing lava veins and rising sparks.", 0x120204, 0x4A0C06, 0xFF5A1A, 0xFFC040, 0f, 0f, Layer.LAVA, Weather.EMBERS);
        add("prism", "Prism", "Slowly turning rainbow beams.", 0x080A1C, 0x1A1E44, 0xFF5AA0, 0x5AE0FF, 0.5f, 0f, Layer.PRISM, Weather.NONE);
        add("pulsar", "Pulsar", "A bright star with a sweeping beam and rings.", 0x04060F, 0x0C1A36, 0x7FD0FF, 0xFFFFFF, 0.8f, 0f, Layer.PULSAR, Weather.NONE);
        add("galaxy", "Spiral galaxy", "A glowing spiral galaxy with soft aurora.", 0x03030C, 0x14123A, 0xB08CFF, 0x5AB0FF, 1f, 0.3f, Layer.GALAXY, Weather.NONE);
        add("black_hole", "Black hole", "A dark core with a swirling bright disk.", 0x020208, 0x0E0A22, 0xFFB45A, 0xFF5A3C, 0.8f, 0f, Layer.VORTEX, Weather.NONE);
        add("giant_planet", "Giant planet", "A ringed planet hanging over the horizon.", 0x04050F, 0x151C3A, 0xE8C48A, 0xA88AFF, 0.9f, 0f, Layer.RINGED_PLANET, Weather.NONE);
        add("meteors", "Meteor shower", "Streaks flying out of one point of the sky.", 0x03050E, 0x0E1630, 0xFFFFFF, 0x9FD0FF, 0.9f, 0f, Layer.METEORS, Weather.NONE);
        add("warp", "Warp", "Stars streak past as if at light speed.", 0x010208, 0x060A1C, 0xBFD8FF, 0xFFFFFF, 0f, 0f, Layer.WARP, Weather.NONE);
        add("fireworks", "Fireworks", "Colourful bursts across a night sky.", 0x05040F, 0x161030, 0xFF5A5A, 0x5AFFB0, 0.5f, 0f, Layer.FIREWORKS, Weather.NONE);
        add("biolume", "Biolume", "Soft glowing orbs drifting up, like the deep sea.", 0x010A14, 0x04304A, 0x3CFFE0, 0x5A9CFF, 0f, 0f, Layer.ORBS, Weather.NONE);
        add("hologrid", "Hologram", "A glowing grid dome with a scan line.", 0x020814, 0x06284A, 0x3CE8FF, 0x7F5AFF, 0.3f, 0f, Layer.GRID, Weather.NONE);
        add("silk", "Silk", "Mint and violet ribbons waving across the night.", 0x060814, 0x14123A, 0x5AFFC8, 0xA07CFF, 0.5f, 0f, Layer.SILK, Weather.NONE);
        add("rift", "Rift", "A glowing tear in the sky leaking violet and cyan energy.", 0x050310, 0x180A38, 0xB05AFF, 0x3CE8FF, 0.4f, 0f, Layer.RIFT, Weather.NONE);
        add("twin_suns", "Twin suns", "Two suns setting over an alien dusk.", 0x1A0A38, 0xFF7A4B, 0xFFC86A, 0xFF5A8A, 0.1f, 0f, Layer.TWIN_SUNS, Weather.NONE);
        add("supernova", "Supernova", "A bright core with rays and shock rings.", 0x04030C, 0x2A0A28, 0xFFFFFF, 0xFF7ACD, 0.6f, 0f, Layer.SUPERNOVA, Weather.NONE);
        add("crystal", "Crystal", "The sky split into shards with bright seams.", 0x070A1C, 0x243A6A, 0x9FE0FF, 0xE0B0FF, 0.3f, 0f, Layer.SHARDS, Weather.NONE);
        add("plasma", "Plasma", "A plasma ball low in the sky with crawling arcs.", 0x040310, 0x1A0A3A, 0xB06CFF, 0x5AA0FF, 0.3f, 0f, Layer.PLASMA, Weather.NONE);
        add("kaleido", "Kaleidoscope", "Mirrored slices of shifting colour.", 0x080818, 0x201840, 0xFF6CB0, 0x6CC8FF, 0f, 0f, Layer.KALEIDO, Weather.NONE);
        add("watercolor", "Watercolour", "Pastel blots with falling petals.", 0x4A4A8A, 0xF0B0C8, 0xA8E0D0, 0xFFD0A8, 0f, 0f, Layer.WATERCOLOR, Weather.PETALS);
        add("light_pillars", "Light pillars", "Beams of light rise from the horizon.", 0x05071A, 0x14204A, 0x7FB8FF, 0xFF8AE0, 0.6f, 0f, Layer.BEAMS, Weather.NONE);
        ALL.add(new SkyPreset(CUSTOM_ID, "Custom sky", "Your own colours, lights and weather.",
            0x0A0F24, 0x23306A, 0x3CE8FF, 0xFF6CD0, 0.7f, 0.6f, Layer.AURORA, Weather.NONE, false, false));
    }

    public static List<SkyPreset> all() { return Collections.unmodifiableList(ALL); }
    public static int count() { return ALL.size(); }

    public static SkyPreset byId(String id) {
        if (id != null) for (SkyPreset p : ALL) if (p.id.equals(id)) return p;
        return ALL.get(0);
    }

    public static int indexOf(String id) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).id.equals(id)) return i;
        return 0;
    }

    public static SkyPreset at(int i) { return ALL.get(Math.floorMod(i, ALL.size())); }

    /** Preset to use for a "new song, new sky" shuffle; never returns the current one or the custom entry. */
    public static SkyPreset shuffle(String currentId, long seed) {
        int n = ALL.size() - 1; // exclude custom
        int cur = indexOf(currentId);
        int pick = (int) Math.floorMod(seed * 2862933555777941757L + 3037000493L, (long) (n - 1));
        if (pick >= cur) pick++;
        return ALL.get(Math.min(pick, n - 1));
    }
}
