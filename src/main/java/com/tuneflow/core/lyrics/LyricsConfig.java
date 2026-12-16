package com.tuneflow.core.lyrics;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/**
 * Every setting of the standalone Lyrics system, in its own file ({@code tuneflow-lyrics.properties}), independent of
 * the Spotify/HUD settings. Pure Java: loading never throws (a damaged file falls back to defaults and records why),
 * saving is atomic, and each group can be reset on its own.
 */
public final class LyricsConfig {
    public static final int SCHEMA = 2;

    public enum Place { BOTTOM, MIDDLE, TOP, CUSTOM }
    public enum Align { CENTER, LEFT, RIGHT }
    public enum Anim { KARAOKE, SLIDE, FADE, POP, MINIMAL }
    public enum Corner { SQUARE, ROUNDED, PILL }
    public enum Group { ALL, POSITION, SIZE, LINES, COLORS, BACKGROUND, TEXT, ANIMATION, SYNC, BEHAVIOUR,
        WORLD, ROTATION, DEPTH, LAYOUT, FONT, EFFECTS, MOTION, BACKDROP3D, FLY }
    public enum Render { FLYING, WORLD_3D, HUD_2D }
    public enum FlyPreset { CINEMATIC_FLOAT, FLYING, DEEP_SPACE, SLOW_DRIFT, SPIRAL_FLOW, WAVE_MOTION, ATMOSPHERIC, MINIMAL, RANDOM_CINEMATIC }
    public enum Quality { LOW, MEDIUM, HIGH }
    public enum Follow { FOLLOW_VIEW, WORLD_FIXED }
    public enum Billboard { FACE_CAMERA, YAW_ONLY, FIXED_WORLD }
    public enum Layout { VERTICAL, HORIZONTAL, CINEMATIC, DEPTH_LAYERS, CIRCULAR, WAVE, CUSTOM }
    public enum Motion { FLOATING, SMOOTH_RISE, SOFT_WAVE, CINEMATIC_DRIFT, ROTATION_3D, DEPTH_TRANSITION, FADE, SMOOTH_SCALE, GENTLE_BOUNCE, KARAOKE_MOTION, MINIMAL_3D, CUSTOM }
    public enum Dir { UP, DOWN, LEFT, RIGHT }
    public enum Spin { CLOCKWISE, COUNTER }
    public enum FontFamily { DEFAULT, UNIFORM, ALT, ILLAGER, SANS, ROUNDED, HAND, CUSTOM }
    public enum BgStyle { NONE, TRANSPARENT, SOFT, SLAB, CINEMATIC }
    public enum Preset { FRONT, LOW, HIGH, LEFT_SIDE, RIGHT_SIDE, CINEMA, CUSTOM }
    public enum SyncMode { PLAYBACK, ANTICIPATE }

    // ---- behaviour
    public boolean enabled = true;
    public boolean showCurrent = true;
    public boolean autoShow = true;          // false: hidden until toggled with /tuneflow lyrics
    public boolean hideWhenNoTrack = true;   // also hides when Spotify stops
    public boolean showWhenPaused = true;
    public boolean showStatus = true;        // small "Loading lyrics..." / "No lyrics" chip
    public boolean allowPlain = true;        // show unsynced lyrics (as text, clearly labelled)
    public boolean cacheOnDisk = true;

    // ---- position
    public Place place = Place.BOTTOM;
    public float x = 0.5f, y = 0.80f;        // CUSTOM position (fractions of the screen)
    public int bottomMargin = 70;            // BOTTOM preset: distance of the current line from the bottom (GUI px)
    public float width = 0.62f;              // text width as a fraction of the screen
    public Align align = Align.CENTER;

    // ---- sizes
    public float size = 1.3f;                // overall
    public float currentSize = 1.0f, prevSize = 0.78f, nextSize = 0.78f;
    public float lineSpacing = 1.0f;

    // ---- lines
    public int prevLines = 1, nextLines = 1; // 0..3 each
    public float prevFade = 0.55f, nextFade = 0.55f;   // how fast the lines fade away from the current one (0 = no fade)

    // ---- colours (ARGB, alpha ignored) and per-group opacity
    public int currentColor = 0xFFFFC2DC, prevColor = 0xFFB4B8C4, nextColor = 0xFFC9CDD8;
    public int highlightColor = 0xFFFF8FC1, borderColor = 0xFFFFFFFF, shadowColor = 0xFF000000, bgColor = 0xFF05080E;
    public float currentOpacity = 1f, prevOpacity = 0.55f, nextOpacity = 0.7f, opacity = 1f;

    // ---- background
    public boolean bgEnabled = true;
    public float bgOpacity = 0.45f;
    public int bgPadding = 7;
    public Corner bgCorner = Corner.ROUNDED;
    public float bgWidth = 0f;               // 0 = fit the text, otherwise a fixed fraction of the screen
    public int bgHeightExtra = 0;
    public boolean border = false;

    // ---- text
    public boolean boldCurrent = true, shadow = true, outline = false;

    // ---- animation
    public boolean animEnabled = true;
    public Anim anim = Anim.KARAOKE;
    public float animSpeed = 1f, animStrength = 1f, highlight = 1f;
    public int fadeInMs = 250, fadeOutMs = 250;

    // ---- sync
    /** Milliseconds added to the playback position before choosing the line: positive = lyrics earlier, negative = later. */
    public int syncMs = 0;


    // ================================================================= 0.8.2: floating 3D lyrics (world space)
    public Render render = Render.FLYING;
    public boolean throughWalls = true;        // false: blocks can hide the text (depth-tested)
    public boolean hideWithHud = true;         // F1 hides the lyrics too

    // ---- world position
    public Follow follow = Follow.FOLLOW_VIEW;
    public Preset preset = Preset.FRONT;
    public float followLag = 0.35f;            // 0 = rigid, 1 = slow soft follow
    public float distance = 3.4f;              // blocks in front of the camera / of the anchor
    public float hOffset = 0f, vOffset = -0.35f, depthOffset = 0f;
    public float worldX = 0f, worldY = 0f, worldZ = 0f;   // WORLD_FIXED: offset from the anchor
    public float nearLimit = 1.0f, farLimit = 40f;

    // ---- rotation
    public Billboard billboard = Billboard.FACE_CAMERA;
    public float rotX = 0f, rotY = 0f, rotZ = 0f;
    public float fixedYaw = 0f;
    public float rotSpeed = 0f;                // continuous spin of the whole block (deg/s)
    public Spin rotDir = Spin.CLOCKWISE;

    // ---- 3D scale + depth
    public float scale3d = 1.0f, depthScale = 0.0f, distanceScaling = 0.0f;
    public float textDepth = 0.35f, depthSeparation = 0.35f, perspective = 1.0f, depthMove = 0.5f;

    // ---- layout
    public Layout layout = Layout.VERTICAL;
    public Dir order = Dir.DOWN;               // where the NEXT lines appear relative to the current one
    public float customDx = 0f, customDy = 0.45f, customDz = 0.25f, customYaw = 0f;

    // ---- motion
    public Motion motion = Motion.FLOATING;
    public Dir motionDir = Dir.UP;
    public float floatSpeed = 1f, floatHeight = 0.06f, swayAngle = 6f, intensity = 1f, smoothness = 0.7f;
    public int transitionMs = 450;
    public boolean freezeOnPause = true;
    public float cFloat = 1f, cSway = 0f, cDepth = 0f, cPulse = 0f;   // CUSTOM motion mix

    // ---- fonts
    public FontFamily fontCurrent = FontFamily.DEFAULT, fontSecondary = FontFamily.DEFAULT;
    public String fontCustom = "";             // a resource-pack font id such as "mypack:fancy" (used by FontFamily.CUSTOM)
    public boolean italicCurrent = false, boldSecondary = false, italicSecondary = false;
    public float fontScale = 1f, letterSpacing = 0f, wordSpacing = 0f;

    // ---- extra colours + effects
    public int gradientColor = 0xFF8FD8FF, outlineColor = 0xFFFF8FC1;
    public float textOpacity = 1f, outlineOpacity = 0.9f, shadowOpacity = 0.7f;
    public boolean gradientText = false, glow = false, softOutline = false, shadow3d = true, neon = false, cinematicHighlight = false, karaokeHighlight = true;

    // ---- 3D backdrop
    public BgStyle bgStyle = BgStyle.SOFT;
    public float bgScale = 1f, bgDepth = 0.06f, bgRotation = 0f;
    public boolean bgAnimate = false;

    // ---- sync
    public SyncMode syncMode = SyncMode.PLAYBACK;
    public int leadMs = 120;                   // ANTICIPATE: lines start this much earlier so the motion lands on the beat

    // ---- flying lyrics (each line is a world-anchored object with its own position)
    public FlyPreset flyPreset = FlyPreset.CINEMATIC_FLOAT;
    public float flySpeed = 1.1f, spawnDistance = 9f, spawnHeight = 0.4f, spawnSpread = 1.6f, flyLife = 8f, flyScale = 2.2f, flyIntensity = 1f;
    public int maxActive = 5;
    public boolean flyFollowView = false;      // false: lines stay where they spawned (real world positions)
    public Align alignArabic = Align.CENTER, alignEnglish = Align.CENTER;
    public Quality quality = Quality.MEDIUM;

    // ---- advanced
    public int maxLayers = 4;                  // cap of extrusion layers (performance)
    public float maxLinePx = 300f;             // wrap / shrink limit of one line (text pixels)
    public boolean previewOrbit = true;        // the settings preview swings the camera so depth is visible

    // reflection table for the 0.8.2 fields: name, min, max (numbers only), group
    private record Spec(String name, double lo, double hi, Group g) {}
    private static final java.util.List<Spec> SPECS = new java.util.ArrayList<>();
    private static void n(String name, double lo, double hi, Group g) { SPECS.add(new Spec(name, lo, hi, g)); }
    private static void o(String name, Group g) { SPECS.add(new Spec(name, 0, 0, g)); }   // boolean / enum / colour / string
    static {
        o("flyPreset", Group.FLY); n("flySpeed", 0, 4, Group.FLY); n("spawnDistance", 3, 30, Group.FLY); n("spawnHeight", -3, 5, Group.FLY);
        n("spawnSpread", 0, 6, Group.FLY); n("flyLife", 3, 20, Group.FLY); n("flyScale", 0.6, 6, Group.FLY); n("flyIntensity", 0, 2, Group.FLY);
        n("maxActive", 1, 12, Group.FLY); o("flyFollowView", Group.FLY); o("alignArabic", Group.FLY); o("alignEnglish", Group.FLY); o("quality", Group.BEHAVIOUR);
        o("render", Group.BEHAVIOUR); o("throughWalls", Group.BEHAVIOUR); o("hideWithHud", Group.BEHAVIOUR);
        o("follow", Group.WORLD); o("preset", Group.WORLD); n("followLag", 0, 1, Group.WORLD); n("distance", 1.2, 14, Group.WORLD);
        n("hOffset", -4, 4, Group.WORLD); n("vOffset", -3, 3, Group.WORLD); n("depthOffset", -3, 6, Group.WORLD);
        n("worldX", -8, 8, Group.WORLD); n("worldY", -8, 8, Group.WORLD); n("worldZ", -8, 8, Group.WORLD);
        n("nearLimit", 0.3, 6, Group.WORLD); n("farLimit", 8, 96, Group.WORLD);
        o("billboard", Group.ROTATION); n("rotX", -90, 90, Group.ROTATION); n("rotY", -90, 90, Group.ROTATION); n("rotZ", -45, 45, Group.ROTATION);
        n("fixedYaw", -180, 180, Group.ROTATION); n("rotSpeed", 0, 90, Group.ROTATION); o("rotDir", Group.ROTATION);
        n("scale3d", 0.3, 4, Group.DEPTH); n("depthScale", 0, 1, Group.DEPTH); n("distanceScaling", 0, 1, Group.DEPTH);
        n("textDepth", 0, 1, Group.DEPTH); n("depthSeparation", 0, 2, Group.DEPTH); n("perspective", 0.3, 2, Group.DEPTH); n("depthMove", 0, 2, Group.DEPTH);
        o("layout", Group.LAYOUT); o("order", Group.LAYOUT);
        n("customDx", -2, 2, Group.LAYOUT); n("customDy", -2, 2, Group.LAYOUT); n("customDz", -2, 2, Group.LAYOUT); n("customYaw", -60, 60, Group.LAYOUT);
        o("motion", Group.MOTION); o("motionDir", Group.MOTION);
        n("floatSpeed", 0, 4, Group.MOTION); n("floatHeight", 0, 0.4, Group.MOTION); n("swayAngle", 0, 30, Group.MOTION);
        n("intensity", 0, 2, Group.MOTION); n("smoothness", 0, 1, Group.MOTION); n("transitionMs", 0, 2000, Group.MOTION);
        o("freezeOnPause", Group.MOTION); n("cFloat", 0, 1, Group.MOTION); n("cSway", 0, 1, Group.MOTION); n("cDepth", 0, 1, Group.MOTION); n("cPulse", 0, 1, Group.MOTION);
        o("fontCurrent", Group.FONT); o("fontSecondary", Group.FONT); o("fontCustom", Group.FONT);
        o("italicCurrent", Group.FONT); o("boldSecondary", Group.FONT); o("italicSecondary", Group.FONT);
        n("fontScale", 0.5, 2, Group.FONT); n("letterSpacing", 0, 4, Group.FONT); n("wordSpacing", 0, 10, Group.FONT);
        o("gradientColor", Group.EFFECTS); o("outlineColor", Group.EFFECTS);
        n("textOpacity", 0.1, 1, Group.EFFECTS); n("outlineOpacity", 0, 1, Group.EFFECTS); n("shadowOpacity", 0, 1, Group.EFFECTS);
        o("gradientText", Group.EFFECTS); o("glow", Group.EFFECTS); o("softOutline", Group.EFFECTS); o("shadow3d", Group.EFFECTS);
        o("neon", Group.EFFECTS); o("cinematicHighlight", Group.EFFECTS); o("karaokeHighlight", Group.EFFECTS);
        o("bgStyle", Group.BACKDROP3D); n("bgScale", 0.6, 2, Group.BACKDROP3D); n("bgDepth", 0, 0.3, Group.BACKDROP3D);
        n("bgRotation", -30, 30, Group.BACKDROP3D); o("bgAnimate", Group.BACKDROP3D);
        o("syncMode", Group.SYNC); n("leadMs", 0, 600, Group.SYNC);
        n("maxLayers", 0, 6, Group.DEPTH); n("maxLinePx", 120, 700, Group.SIZE); o("previewOrbit", Group.BEHAVIOUR);
    }

    /** World-position presets: set the placement fields only. */
    public void applyPreset(Preset p) {
        preset = p;
        switch (p) {
            case FRONT -> { distance = 3.4f; hOffset = 0; vOffset = -0.35f; depthOffset = 0; rotY = 0; rotX = 0; }
            case LOW -> { distance = 3.0f; hOffset = 0; vOffset = -1.15f; depthOffset = 0; rotX = -12; rotY = 0; }
            case HIGH -> { distance = 3.8f; hOffset = 0; vOffset = 1.2f; depthOffset = 0; rotX = 10; rotY = 0; }
            case LEFT_SIDE -> { distance = 3.6f; hOffset = -1.8f; vOffset = -0.2f; depthOffset = 0; rotY = 18; rotX = 0; }
            case RIGHT_SIDE -> { distance = 3.6f; hOffset = 1.8f; vOffset = -0.2f; depthOffset = 0; rotY = -18; rotX = 0; }
            case CINEMA -> { distance = 5.5f; hOffset = 0; vOffset = -0.6f; depthOffset = 0; rotX = 0; rotY = 0; layout = Layout.CINEMATIC; }
            case CUSTOM -> { }
        }
    }

    private void normalize3d() {
        for (Spec sp : SPECS) {
            try {
                var f = LyricsConfig.class.getField(sp.name);
                if (f.getType() == float.class) { float v = f.getFloat(this); f.setFloat(this, Float.isFinite(v) ? (float) Math.max(sp.lo, Math.min(sp.hi, v)) : (float) sp.lo); }
                else if (f.getType() == int.class && sp.hi > sp.lo) f.setInt(this, (int) Math.max(sp.lo, Math.min(sp.hi, f.getInt(this))));
                else if (f.getType() == String.class && f.get(this) == null) f.set(this, "");
                else if (f.getType().isEnum() && f.get(this) == null) f.set(this, f.getType().getEnumConstants()[0]);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(sp.name, e); }
        }
        if (fontCustom.length() > 80) fontCustom = fontCustom.substring(0, 80);
    }

    /** The legacy groups also own a few 0.8.2 fields (render mode, sizes...). */
    private void reset3dIfRelated(Group g) {
        if (g == Group.ALL) { reset3d(Group.ALL); return; }
        if (g == Group.BEHAVIOUR) reset3d(Group.BEHAVIOUR);
        if (g == Group.SIZE) reset3d(Group.SIZE);
    }

    private void reset3d(Group g) {
        LyricsConfig d = new LyricsConfig();
        for (Spec sp : SPECS) {
            if (g != Group.ALL && sp.g != g) continue;
            try { var f = LyricsConfig.class.getField(sp.name); f.set(this, f.get(d)); }
            catch (ReflectiveOperationException e) { throw new IllegalStateException(sp.name, e); }
        }
    }

    private void read3d(Properties p) {
        LyricsConfig d = new LyricsConfig();
        for (Spec sp : SPECS) {
            try {
                var f = LyricsConfig.class.getField(sp.name);
                String v = p.getProperty(sp.name);
                Class<?> t = f.getType();
                if (v == null) { f.set(this, f.get(d)); continue; }
                v = v.trim();
                try {
                    if (t == float.class) f.setFloat(this, Float.parseFloat(v));
                    else if (t == int.class) { if (sp.name.endsWith("Color")) f.setInt(this, 0xFF000000 | (int) (Long.parseLong(v.replace("#", ""), 16) & 0xFFFFFF)); else f.setInt(this, Integer.parseInt(v)); }
                    else if (t == boolean.class) f.setBoolean(this, Boolean.parseBoolean(v));
                    else if (t == String.class) f.set(this, v);
                    else if (t.isEnum()) f.set(this, enumOf(t, v, f.get(d)));
                } catch (NumberFormatException bad) { f.set(this, f.get(d)); }
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(sp.name, e); }
        }
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static Object enumOf(Class<?> t, String v, Object dflt) {
        try { return Enum.valueOf((Class) t, v.toUpperCase()); } catch (IllegalArgumentException e) { return dflt; }
    }

    private void write3d(Properties p) {
        for (Spec sp : SPECS) {
            try {
                var f = LyricsConfig.class.getField(sp.name);
                Object v = f.get(this);
                if (v instanceof Integer i && sp.name.endsWith("Color")) p.setProperty(sp.name, String.format("%06X", i & 0xFFFFFF));
                else p.setProperty(sp.name, v instanceof Enum<?> en ? en.name() : String.valueOf(v));
            } catch (ReflectiveOperationException e) { throw new IllegalStateException(sp.name, e); }
        }
    }

    /** Why the last load fell back to defaults ("" when it did not). */
    public transient String loadNote = "";

    public void normalize() {
        normalize3d();
        x = c(x, 0f, 1f); y = c(y, 0.04f, 0.98f); bottomMargin = c(bottomMargin, 40, 200);
        width = c(width, 0.25f, 0.95f);
        size = c(size, 0.6f, 3f); currentSize = c(currentSize, 0.6f, 2f); prevSize = c(prevSize, 0.4f, 1.6f); nextSize = c(nextSize, 0.4f, 1.6f);
        lineSpacing = c(lineSpacing, 0.6f, 2f);
        prevLines = c(prevLines, 0, 3); nextLines = c(nextLines, 0, 3);
        prevFade = c(prevFade, 0f, 1f); nextFade = c(nextFade, 0f, 1f);
        currentOpacity = c(currentOpacity, 0.1f, 1f); prevOpacity = c(prevOpacity, 0f, 1f); nextOpacity = c(nextOpacity, 0f, 1f);
        opacity = c(opacity, 0.1f, 1f);
        bgOpacity = c(bgOpacity, 0f, 1f); bgPadding = c(bgPadding, 0, 24); bgWidth = bgWidth <= 0f ? 0f : c(bgWidth, 0.25f, 1f);
        bgHeightExtra = c(bgHeightExtra, 0, 40);
        animSpeed = c(animSpeed, 0.3f, 3f); animStrength = c(animStrength, 0f, 1.5f); highlight = c(highlight, 0f, 1.5f);
        fadeInMs = c(fadeInMs, 0, 1500); fadeOutMs = c(fadeOutMs, 0, 1500);
        syncMs = c(syncMs, -5000, 5000);
        if (place == null) place = Place.BOTTOM;
        if (align == null) align = Align.CENTER;
        if (anim == null) anim = Anim.KARAOKE;
        if (bgCorner == null) bgCorner = Corner.ROUNDED;
    }

    /** Restores one group to its default values and leaves every other setting alone. */
    public void reset(Group g) {
        LyricsConfig d = new LyricsConfig();
        switch (g) {
            case ALL -> copyFrom(d);
            case BEHAVIOUR -> { enabled = d.enabled; showCurrent = d.showCurrent; autoShow = d.autoShow; hideWhenNoTrack = d.hideWhenNoTrack;
                showWhenPaused = d.showWhenPaused; showStatus = d.showStatus; allowPlain = d.allowPlain; cacheOnDisk = d.cacheOnDisk; }
            case POSITION -> { place = d.place; x = d.x; y = d.y; bottomMargin = d.bottomMargin; width = d.width; align = d.align; }
            case SIZE -> { size = d.size; currentSize = d.currentSize; prevSize = d.prevSize; nextSize = d.nextSize; lineSpacing = d.lineSpacing; }
            case LINES -> { prevLines = d.prevLines; nextLines = d.nextLines; prevFade = d.prevFade; nextFade = d.nextFade; }
            case COLORS -> { currentColor = d.currentColor; prevColor = d.prevColor; nextColor = d.nextColor; highlightColor = d.highlightColor;
                borderColor = d.borderColor; shadowColor = d.shadowColor; bgColor = d.bgColor;
                currentOpacity = d.currentOpacity; prevOpacity = d.prevOpacity; nextOpacity = d.nextOpacity; opacity = d.opacity; }
            case BACKGROUND -> { bgEnabled = d.bgEnabled; bgOpacity = d.bgOpacity; bgPadding = d.bgPadding; bgCorner = d.bgCorner;
                bgWidth = d.bgWidth; bgHeightExtra = d.bgHeightExtra; border = d.border; }
            case TEXT -> { boldCurrent = d.boldCurrent; shadow = d.shadow; outline = d.outline; }
            case ANIMATION -> { animEnabled = d.animEnabled; anim = d.anim; animSpeed = d.animSpeed; animStrength = d.animStrength;
                highlight = d.highlight; fadeInMs = d.fadeInMs; fadeOutMs = d.fadeOutMs; }
            case SYNC -> { syncMs = d.syncMs; reset3d(Group.SYNC); }
            default -> { }
        }
        if (g == Group.ALL || g == Group.BEHAVIOUR || g == Group.POSITION || g == Group.SIZE || g == Group.ANIMATION || g == Group.COLORS || g == Group.TEXT || g == Group.LINES || g == Group.BACKGROUND) {
            if (g != Group.SYNC) reset3dIfRelated(g);
        } else reset3d(g);
        normalize();
    }

    public void copyFrom(LyricsConfig o) {
        Properties p = new Properties();
        o.writeTo(p);
        readFrom(p);
    }

    // ------------------------------------------------------------------ persistence

    /** Never throws. Missing file = defaults (caller may migrate); unreadable/damaged file = defaults + {@link #loadNote}. */
    public static LyricsConfig load(Path file) {
        LyricsConfig c = new LyricsConfig();
        if (file == null || !Files.exists(file)) return c;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException | RuntimeException e) {
            c.loadNote = "lyrics settings unreadable (" + e.getClass().getSimpleName() + "), defaults used";
            return c;
        }
        try {
            c.readFrom(p);
        } catch (RuntimeException e) {
            c = new LyricsConfig();
            c.loadNote = "lyrics settings damaged (" + e.getClass().getSimpleName() + "), defaults used";
        }
        return c;
    }

    public static boolean exists(Path file) { return file != null && Files.exists(file); }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Properties p = new Properties();
        writeTo(p);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tmp)) { p.store(out, "TuneFlow lyrics settings"); }
        try {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailed) {
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void readFrom(Properties p) {
        enabled = b(p, "enabled", true); showCurrent = b(p, "showCurrent", true); autoShow = b(p, "autoShow", true);
        hideWhenNoTrack = b(p, "hideWhenNoTrack", true); showWhenPaused = b(p, "showWhenPaused", true);
        showStatus = b(p, "showStatus", true); allowPlain = b(p, "allowPlain", true); cacheOnDisk = b(p, "cacheOnDisk", true);
        place = e(p, "place", Place.BOTTOM); x = f(p, "x", 0.5f); y = f(p, "y", 0.80f); bottomMargin = i(p, "bottomMargin", 70);
        width = f(p, "width", 0.62f); align = e(p, "align", Align.CENTER);
        size = f(p, "size", 1.3f); currentSize = f(p, "currentSize", 1f); prevSize = f(p, "prevSize", 0.78f); nextSize = f(p, "nextSize", 0.78f);
        lineSpacing = f(p, "lineSpacing", 1f);
        prevLines = i(p, "prevLines", 1); nextLines = i(p, "nextLines", 1); prevFade = f(p, "prevFade", 0.55f); nextFade = f(p, "nextFade", 0.55f);
        currentColor = col(p, "currentColor", 0xFFFFC2DC); prevColor = col(p, "prevColor", 0xFFB4B8C4); nextColor = col(p, "nextColor", 0xFFC9CDD8);
        highlightColor = col(p, "highlightColor", 0xFFFF8FC1); borderColor = col(p, "borderColor", 0xFFFFFFFF);
        shadowColor = col(p, "shadowColor", 0xFF000000); bgColor = col(p, "bgColor", 0xFF05080E);
        currentOpacity = f(p, "currentOpacity", 1f); prevOpacity = f(p, "prevOpacity", 0.55f); nextOpacity = f(p, "nextOpacity", 0.7f);
        opacity = f(p, "opacity", 1f);
        bgEnabled = b(p, "bgEnabled", true); bgOpacity = f(p, "bgOpacity", 0.45f); bgPadding = i(p, "bgPadding", 7);
        bgCorner = e(p, "bgCorner", Corner.ROUNDED); bgWidth = f(p, "bgWidth", 0f); bgHeightExtra = i(p, "bgHeightExtra", 0); border = b(p, "border", false);
        boldCurrent = b(p, "boldCurrent", true); shadow = b(p, "shadow", true); outline = b(p, "outline", false);
        animEnabled = b(p, "animEnabled", true); anim = e(p, "anim", Anim.KARAOKE); animSpeed = f(p, "animSpeed", 1f);
        animStrength = f(p, "animStrength", 1f); highlight = f(p, "highlight", 1f); fadeInMs = i(p, "fadeInMs", 250); fadeOutMs = i(p, "fadeOutMs", 250);
        syncMs = i(p, "syncMs", 0);
        read3d(p);
        normalize();
    }

    public void writeTo(Properties p) {
        p.setProperty("schema", Integer.toString(SCHEMA));
        pb(p, "enabled", enabled); pb(p, "showCurrent", showCurrent); pb(p, "autoShow", autoShow); pb(p, "hideWhenNoTrack", hideWhenNoTrack);
        pb(p, "showWhenPaused", showWhenPaused); pb(p, "showStatus", showStatus); pb(p, "allowPlain", allowPlain); pb(p, "cacheOnDisk", cacheOnDisk);
        p.setProperty("place", place.name()); pf(p, "x", x); pf(p, "y", y); pi(p, "bottomMargin", bottomMargin); pf(p, "width", width);
        p.setProperty("align", align.name());
        pf(p, "size", size); pf(p, "currentSize", currentSize); pf(p, "prevSize", prevSize); pf(p, "nextSize", nextSize); pf(p, "lineSpacing", lineSpacing);
        pi(p, "prevLines", prevLines); pi(p, "nextLines", nextLines); pf(p, "prevFade", prevFade); pf(p, "nextFade", nextFade);
        pc(p, "currentColor", currentColor); pc(p, "prevColor", prevColor); pc(p, "nextColor", nextColor); pc(p, "highlightColor", highlightColor);
        pc(p, "borderColor", borderColor); pc(p, "shadowColor", shadowColor); pc(p, "bgColor", bgColor);
        pf(p, "currentOpacity", currentOpacity); pf(p, "prevOpacity", prevOpacity); pf(p, "nextOpacity", nextOpacity); pf(p, "opacity", opacity);
        pb(p, "bgEnabled", bgEnabled); pf(p, "bgOpacity", bgOpacity); pi(p, "bgPadding", bgPadding); p.setProperty("bgCorner", bgCorner.name());
        pf(p, "bgWidth", bgWidth); pi(p, "bgHeightExtra", bgHeightExtra); pb(p, "border", border);
        pb(p, "boldCurrent", boldCurrent); pb(p, "shadow", shadow); pb(p, "outline", outline);
        pb(p, "animEnabled", animEnabled); p.setProperty("anim", anim.name()); pf(p, "animSpeed", animSpeed); pf(p, "animStrength", animStrength);
        pf(p, "highlight", highlight); pi(p, "fadeInMs", fadeInMs); pi(p, "fadeOutMs", fadeOutMs);
        pi(p, "syncMs", syncMs);
        write3d(p);
    }

    // ---- helpers
    private static void pb(Properties p, String k, boolean v) { p.setProperty(k, Boolean.toString(v)); }
    private static void pf(Properties p, String k, float v) { p.setProperty(k, Float.toString(v)); }
    private static void pi(Properties p, String k, int v) { p.setProperty(k, Integer.toString(v)); }
    private static void pc(Properties p, String k, int v) { p.setProperty(k, String.format("%06X", v & 0xFFFFFF)); }
    private static boolean b(Properties p, String k, boolean d) { String v = p.getProperty(k); return v == null ? d : Boolean.parseBoolean(v.trim()); }
    private static int i(Properties p, String k, int d) { try { return Integer.parseInt(p.getProperty(k, Integer.toString(d)).trim()); } catch (NumberFormatException e) { return d; } }
    private static float f(Properties p, String k, float d) {
        try { float v = Float.parseFloat(p.getProperty(k, Float.toString(d)).trim()); return Float.isFinite(v) ? v : d; } catch (NumberFormatException e) { return d; }
    }
    private static int col(Properties p, String k, int d) {
        String v = p.getProperty(k);
        if (v == null) return d;
        try { return 0xFF000000 | (int) (Long.parseLong(v.trim().replace("#", ""), 16) & 0xFFFFFF); } catch (NumberFormatException e) { return d; }
    }
    private static <E extends Enum<E>> E e(Properties p, String k, E d) {
        String v = p.getProperty(k);
        if (v == null) return d;
        try { return Enum.valueOf(d.getDeclaringClass(), v.trim().toUpperCase()); } catch (IllegalArgumentException ex) { return d; }
    }
    private static float c(float v, float lo, float hi) { return Float.isNaN(v) ? lo : (v < lo ? lo : (v > hi ? hi : v)); }
    private static int c(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
