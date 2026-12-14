package com.tuneflow.core.settings;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * All user-tunable options. Persisted to config/tuneflow.properties.
 * The four 0.1 keys (miniHud, skyLyrics, glow, accent) are still read and written so older
 * configs keep working.
 */
public final class TuneFlowSettings {
    public static final int SCHEMA = 5;

    public enum HudMode { OFF, AUTO, ALWAYS }
    public enum Anchor { TOP_LEFT, TOP_CENTER, TOP_RIGHT, MIDDLE_LEFT, MIDDLE_RIGHT, BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT }
    public enum Layout { COMPACT, EXPANDED, AUTO }
    public enum Style { GLASS, SOLID, MINIMAL }
    public enum EnterAnim { SLIDE, POP, FADE }
    public enum SongAnim { CROSSFADE, SLIDE, ZOOM }
    public enum AccentMode { ALBUM, PRESET, CUSTOM }
    public enum SkyPresetWeather { PRESET, NONE, RAIN, SNOW, EMBERS, PETALS }
    public enum KillTargets { PLAYERS, ALL }
    public enum PerfMode { AUTO, QUALITY, BALANCED, PERFORMANCE }

    public static final String[] PRESET_NAMES = { "Cyan", "Violet", "Pink", "Mint", "Amber", "Crimson" };
    public static final int[] PRESET_COLORS = {
        0xFF27D9E8, 0xFF9B7BFF, 0xFFFF76B7, 0xFF71E6A1, 0xFFFFC857, 0xFFFF5A5F
    };

    // ---- HUD ----
    public HudMode hudMode = HudMode.AUTO;
    public Anchor anchor = Anchor.TOP_LEFT;
    public Layout layout = Layout.AUTO;
    public Style style = Style.GLASS;
    public float hudScale = 1.0f;       // 0.6 - 1.8
    public float hudOpacity = 0.95f;    // 0.3 - 1
    public int offsetX = 8;             // 0 - 200 (gui px)
    public int offsetY = 8;
    public float autoHideSec = 6f;      // 2 - 30
    public int cornerRadius = 4;        // 0 - 6
    public boolean showCover = true;
    public boolean showProgress = true;
    public boolean showEqualizer = true;
    public boolean showLyrics = true;
    public int lyricRows = 2;           // 1 - 3
    public boolean glow = true;

    // ---- Animation ----
    public EnterAnim enterAnim = EnterAnim.SLIDE;
    public SongAnim songAnim = SongAnim.CROSSFADE;
    public float animSpeed = 1.0f;      // 0.5 - 2
    public boolean reducedMotion = false;

    // ---- Sky / world effects ----
    public boolean skyEffects = true;
    public float skyTint = 0.35f;       // 0 - 1   (fog/horizon colour blend)
    public float aurora = 0.55f;        // 0 - 1
    public float stars = 0.6f;          // 0 - 1
    public boolean skyPulse = true;
    public boolean skyLyrics = true;    // existing 0.1 feature: current line floating at the top when looking up
    public String skyPreset = "music";  // id from SkyPreset
    public float skyStrength = 0.8f;    // 0.1 - 1  overall look strength
    public float skySpeed = 1.0f;       // 0.2 - 3  animation speed
    public boolean skyAlways = true;    // keep the sky when nothing is playing
    public boolean skyDay = false;      // also draw during daytime
    public boolean skyShuffle = false;  // new random sky on every song change
    public boolean skyEverywhere = false; // also when not looking up / no open sky (faint wash)
    public SkyPresetWeather weather = SkyPresetWeather.PRESET; // PRESET = use the sky's own weather
    public float weatherAmount = 0.6f;  // 0 - 1
    public int customTop = 0xFF0A0F24, customHorizon = 0xFF23306A, customLight1 = 0xFF3CE8FF, customLight2 = 0xFFFF6CD0;
    public String customWeather = "NONE";
    public boolean skyWords = false;    // sky lyrics word by word
    public int skyQuality = 0;          // 3D sky detail: 0 auto (follows the performance governor), 1 low, 2 medium, 3 high

    // ---- Kill effects ----
    public boolean killFx = true;
    public String killFxId = "lightning";   // KillEffect id or "random"
    public float killFxStrength = 0.9f;     // 0.2 - 1.5
    public float killFxSpeed = 1.0f;        // 0.5 - 2
    public boolean killFxCustomColor = false;
    public int killFxColor = 0xFFFF5A5F;
    public KillTargets killFxTargets = KillTargets.ALL;

    // ---- Cosmetics (one item per slot; empty = none) ----
    public boolean cosmetics = true;
    public String cosHead = "", cosFace = "", cosBack = "", cosShoulder = "", cosPet = "";
    public float cosSize = 1.0f;            // 0.5 - 2
    public boolean cosTint = false;
    public int cosColor = 0xFFFFC857;
    public boolean cosFirstPersonPet = true;

    // ---- Spotify (PKCE: only the public Client ID is stored, never a secret) ----
    public boolean spotifyEnabled = false; // optional Web API source; the Android companion (MediaSession) is the default
    public String spotifyClientId = "";

    // ---- Colours ----
    public AccentMode accentMode = AccentMode.ALBUM;
    public int accentPreset = 0;
    public int customAccent = 0xFF9B7BFF;

    // ---- Performance ----
    public PerfMode perfMode = PerfMode.AUTO;
    public int pollIntervalMs = 1000;   // 500 - 5000
    public int lyricOffsetMs = 0;       // -2000 .. 2000 (positive = lyrics appear later)

    // ---- Lyrics HUD (standalone, independent of the song card) ----
    public boolean lyricsHud = true;
    public float lyricsX = 0.5f;        // 0..1 horizontal centre of the block
    public float lyricsY = 0.80f;       // 0..1 vertical position of the current line
    public float lyricsScale = 1.3f;    // 0.7 .. 3
    public float lyricsOpacity = 1f;    // 0.2 .. 1
    public boolean lyricsBackdrop = true;
    public boolean lyricsNext = true;   // show the next line (and the previous one, dimmed)

    public void normalize() {
        hudScale = clamp(hudScale, 0.6f, 1.8f);
        hudOpacity = clamp(hudOpacity, 0.3f, 1f);
        offsetX = clamp(offsetX, 0, 200);
        offsetY = clamp(offsetY, 0, 200);
        autoHideSec = clamp(autoHideSec, 2f, 30f);
        cornerRadius = clamp(cornerRadius, 0, 6);
        lyricRows = clamp(lyricRows, 1, 3);
        animSpeed = clamp(animSpeed, 0.5f, 2f);
        skyTint = clamp(skyTint, 0f, 1f);
        aurora = clamp(aurora, 0f, 1f);
        stars = clamp(stars, 0f, 1f);
        skyStrength = clamp(skyStrength, 0.1f, 1f);
        skySpeed = clamp(skySpeed, 0.2f, 3f);
        weatherAmount = clamp(weatherAmount, 0f, 1f);
        if (skyPreset == null || skyPreset.isEmpty()) skyPreset = "music";
        customTop |= 0xFF000000; customHorizon |= 0xFF000000; customLight1 |= 0xFF000000; customLight2 |= 0xFF000000;
        if (customWeather == null) customWeather = "NONE";
        accentPreset = Math.floorMod(accentPreset, PRESET_COLORS.length);
        pollIntervalMs = clamp(pollIntervalMs, 500, 5000);
        lyricOffsetMs = clamp(lyricOffsetMs, -2000, 2000);
        skyQuality = clamp(skyQuality, 0, 3);
        lyricsX = clamp(lyricsX, 0f, 1f); lyricsY = clamp(lyricsY, 0.05f, 0.98f);
        lyricsScale = clamp(lyricsScale, 0.7f, 3f); lyricsOpacity = clamp(lyricsOpacity, 0.2f, 1f);
        customAccent = customAccent | 0xFF000000;
        killFxStrength = clamp(killFxStrength, 0.2f, 1.5f);
        killFxSpeed = clamp(killFxSpeed, 0.5f, 2f);
        killFxColor |= 0xFF000000;
        if (killFxId == null || killFxId.isEmpty()) killFxId = "lightning";
        cosSize = clamp(cosSize, 0.5f, 2f);
        cosColor |= 0xFF000000;
        cosHead = nn(cosHead); cosFace = nn(cosFace); cosBack = nn(cosBack); cosShoulder = nn(cosShoulder); cosPet = nn(cosPet);
        spotifyClientId = spotifyClientId == null ? "" : spotifyClientId.trim();
    }

    private static String nn(String v) { return v == null ? "" : v.trim(); }

    /** Accent used when the album palette is unavailable or the user chose a fixed colour. */
    public int fixedAccent(int albumAccent) {
        return switch (accentMode) {
            case ALBUM -> albumAccent;
            case PRESET -> PRESET_COLORS[Math.floorMod(accentPreset, PRESET_COLORS.length)];
            case CUSTOM -> customAccent | 0xFF000000;
        };
    }

    public void resetToDefaults() { copyFrom(new TuneFlowSettings()); }

    public void copyFrom(TuneFlowSettings o) {
        hudMode = o.hudMode; anchor = o.anchor; layout = o.layout; style = o.style;
        hudScale = o.hudScale; hudOpacity = o.hudOpacity; offsetX = o.offsetX; offsetY = o.offsetY;
        autoHideSec = o.autoHideSec; cornerRadius = o.cornerRadius;
        showCover = o.showCover; showProgress = o.showProgress; showEqualizer = o.showEqualizer;
        showLyrics = o.showLyrics; lyricRows = o.lyricRows; glow = o.glow;
        enterAnim = o.enterAnim; songAnim = o.songAnim; animSpeed = o.animSpeed; reducedMotion = o.reducedMotion;
        skyEffects = o.skyEffects; skyTint = o.skyTint; aurora = o.aurora; stars = o.stars;
        skyPulse = o.skyPulse; skyLyrics = o.skyLyrics;
        skyPreset = o.skyPreset; skyStrength = o.skyStrength; skySpeed = o.skySpeed; skyAlways = o.skyAlways;
        skyDay = o.skyDay; skyShuffle = o.skyShuffle; skyEverywhere = o.skyEverywhere; weather = o.weather;
        weatherAmount = o.weatherAmount; customTop = o.customTop; customHorizon = o.customHorizon;
        customLight1 = o.customLight1; customLight2 = o.customLight2; customWeather = o.customWeather; skyWords = o.skyWords;
        killFx = o.killFx; killFxId = o.killFxId; killFxStrength = o.killFxStrength; killFxSpeed = o.killFxSpeed;
        killFxCustomColor = o.killFxCustomColor; killFxColor = o.killFxColor; killFxTargets = o.killFxTargets;
        cosmetics = o.cosmetics; cosHead = o.cosHead; cosFace = o.cosFace; cosBack = o.cosBack; cosShoulder = o.cosShoulder;
        cosPet = o.cosPet; cosSize = o.cosSize; cosTint = o.cosTint; cosColor = o.cosColor; cosFirstPersonPet = o.cosFirstPersonPet;
        spotifyEnabled = o.spotifyEnabled; spotifyClientId = o.spotifyClientId;
        accentMode = o.accentMode; accentPreset = o.accentPreset; customAccent = o.customAccent;
        perfMode = o.perfMode; pollIntervalMs = o.pollIntervalMs; lyricOffsetMs = o.lyricOffsetMs;
        skyQuality = o.skyQuality;
        lyricsHud = o.lyricsHud; lyricsX = o.lyricsX; lyricsY = o.lyricsY; lyricsScale = o.lyricsScale;
        lyricsOpacity = o.lyricsOpacity; lyricsBackdrop = o.lyricsBackdrop; lyricsNext = o.lyricsNext;
    }

    // ------------------------------------------------------------------ persistence

    public static TuneFlowSettings load(Path file) {
        TuneFlowSettings s = new TuneFlowSettings();
        if (file == null || !Files.exists(file)) return s;
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException | RuntimeException e) {
            return s; // unreadable config -> defaults, never crash the game
        }
        s.readFrom(p);
        return s;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        Properties p = new Properties();
        writeTo(p);
        Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
        try (OutputStream out = Files.newOutputStream(tmp)) {
            p.store(out, "TuneFlow settings");
        }
        try {
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicFailed) {
            Files.move(tmp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void readFrom(Properties p) {
        int schema = geti(p, "schema", 1);
        if (schema < 2) {
            // 0.1 migration: miniHud=true meant "always show"; skyLyrics / glow / accent keep their meaning.
            hudMode = getb(p, "miniHud", false) ? HudMode.ALWAYS : HudMode.AUTO;
            skyLyrics = getb(p, "skyLyrics", true);
            glow = getb(p, "glow", true);
            accentPreset = geti(p, "accent", 0);
            // A saved 0.1 config always contains an explicit colour choice: keep honouring it.
            accentMode = p.containsKey("accent") ? AccentMode.PRESET : AccentMode.ALBUM;
            normalize();
            return;
        }
        hudMode = gete(p, "hudMode", HudMode.AUTO);
        anchor = gete(p, "anchor", Anchor.TOP_LEFT);
        layout = gete(p, "layout", Layout.AUTO);
        style = gete(p, "style", Style.GLASS);
        hudScale = getf(p, "hudScale", 1f);
        hudOpacity = getf(p, "hudOpacity", 0.95f);
        offsetX = geti(p, "offsetX", 8);
        offsetY = geti(p, "offsetY", 8);
        autoHideSec = getf(p, "autoHideSec", 6f);
        cornerRadius = geti(p, "cornerRadius", 4);
        showCover = getb(p, "showCover", true);
        showProgress = getb(p, "showProgress", true);
        showEqualizer = getb(p, "showEqualizer", true);
        showLyrics = getb(p, "showLyrics", true);
        lyricRows = geti(p, "lyricRows", 2);
        glow = getb(p, "glow", true);
        enterAnim = gete(p, "enterAnim", EnterAnim.SLIDE);
        songAnim = gete(p, "songAnim", SongAnim.CROSSFADE);
        animSpeed = getf(p, "animSpeed", 1f);
        reducedMotion = getb(p, "reducedMotion", false);
        skyEffects = getb(p, "skyEffects", true);
        skyTint = getf(p, "skyTint", 0.35f);
        aurora = getf(p, "aurora", 0.55f);
        stars = getf(p, "stars", 0.6f);
        skyPulse = getb(p, "skyPulse", true);
        skyLyrics = getb(p, "skyLyrics", true);
        skyPreset = p.getProperty("skyPreset", "music").trim();
        skyStrength = getf(p, "skyStrength", 0.8f);
        skySpeed = getf(p, "skySpeed", 1f);
        skyAlways = getb(p, "skyAlways", true);
        skyDay = getb(p, "skyDay", false);
        skyShuffle = getb(p, "skyShuffle", false);
        skyEverywhere = getb(p, "skyEverywhere", false);
        weather = gete(p, "weather", SkyPresetWeather.PRESET);
        weatherAmount = getf(p, "weatherAmount", 0.6f);
        customTop = (int) parseColor(p.getProperty("customTop"), 0xFF0A0F24);
        customHorizon = (int) parseColor(p.getProperty("customHorizon"), 0xFF23306A);
        customLight1 = (int) parseColor(p.getProperty("customLight1"), 0xFF3CE8FF);
        customLight2 = (int) parseColor(p.getProperty("customLight2"), 0xFFFF6CD0);
        customWeather = p.getProperty("customWeather", "NONE").trim().toUpperCase();
        skyWords = getb(p, "skyWords", false);
        killFx = getb(p, "killFx", true);
        killFxId = p.getProperty("killFxId", "lightning").trim();
        killFxStrength = getf(p, "killFxStrength", 0.9f);
        killFxSpeed = getf(p, "killFxSpeed", 1f);
        killFxCustomColor = getb(p, "killFxCustomColor", false);
        killFxColor = (int) parseColor(p.getProperty("killFxColor"), 0xFFFF5A5F);
        killFxTargets = gete(p, "killFxTargets", KillTargets.ALL);
        cosmetics = getb(p, "cosmetics", true);
        cosHead = p.getProperty("cosHead", "");
        cosFace = p.getProperty("cosFace", "");
        cosBack = p.getProperty("cosBack", "");
        cosShoulder = p.getProperty("cosShoulder", "");
        cosPet = p.getProperty("cosPet", "");
        cosSize = getf(p, "cosSize", 1f);
        cosTint = getb(p, "cosTint", false);
        cosColor = (int) parseColor(p.getProperty("cosColor"), 0xFFFFC857);
        cosFirstPersonPet = getb(p, "cosFirstPersonPet", true);
        spotifyEnabled = schema >= 5 && getb(p, "spotifyEnabled", false); // pre-0.5 configs: Web API off, companion is the source
        spotifyClientId = p.getProperty("spotifyClientId", "");
        accentMode = gete(p, "accentMode", AccentMode.ALBUM);
        accentPreset = geti(p, "accent", 0);
        customAccent = (int) parseColor(p.getProperty("customAccent"), 0xFF9B7BFF);
        perfMode = gete(p, "perfMode", PerfMode.AUTO);
        pollIntervalMs = geti(p, "pollIntervalMs", 1000);
        lyricOffsetMs = geti(p, "lyricOffsetMs", 0);
        skyQuality = geti(p, "skyQuality", 0);
        lyricsHud = getb(p, "lyricsHud", true);
        lyricsX = getf(p, "lyricsX", 0.5f); lyricsY = getf(p, "lyricsY", 0.80f);
        lyricsScale = getf(p, "lyricsScale", 1.3f); lyricsOpacity = getf(p, "lyricsOpacity", 1f);
        lyricsBackdrop = getb(p, "lyricsBackdrop", true); lyricsNext = getb(p, "lyricsNext", true);
        normalize();
    }

    public void writeTo(Properties p) {
        p.setProperty("schema", Integer.toString(SCHEMA));
        p.setProperty("hudMode", hudMode.name());
        p.setProperty("anchor", anchor.name());
        p.setProperty("layout", layout.name());
        p.setProperty("style", style.name());
        p.setProperty("hudScale", Float.toString(hudScale));
        p.setProperty("hudOpacity", Float.toString(hudOpacity));
        p.setProperty("offsetX", Integer.toString(offsetX));
        p.setProperty("offsetY", Integer.toString(offsetY));
        p.setProperty("autoHideSec", Float.toString(autoHideSec));
        p.setProperty("cornerRadius", Integer.toString(cornerRadius));
        p.setProperty("showCover", Boolean.toString(showCover));
        p.setProperty("showProgress", Boolean.toString(showProgress));
        p.setProperty("showEqualizer", Boolean.toString(showEqualizer));
        p.setProperty("showLyrics", Boolean.toString(showLyrics));
        p.setProperty("lyricRows", Integer.toString(lyricRows));
        p.setProperty("glow", Boolean.toString(glow));
        p.setProperty("enterAnim", enterAnim.name());
        p.setProperty("songAnim", songAnim.name());
        p.setProperty("animSpeed", Float.toString(animSpeed));
        p.setProperty("reducedMotion", Boolean.toString(reducedMotion));
        p.setProperty("skyEffects", Boolean.toString(skyEffects));
        p.setProperty("skyTint", Float.toString(skyTint));
        p.setProperty("aurora", Float.toString(aurora));
        p.setProperty("stars", Float.toString(stars));
        p.setProperty("skyPulse", Boolean.toString(skyPulse));
        p.setProperty("skyLyrics", Boolean.toString(skyLyrics));
        p.setProperty("skyPreset", skyPreset);
        p.setProperty("skyStrength", Float.toString(skyStrength));
        p.setProperty("skySpeed", Float.toString(skySpeed));
        p.setProperty("skyAlways", Boolean.toString(skyAlways));
        p.setProperty("skyDay", Boolean.toString(skyDay));
        p.setProperty("skyShuffle", Boolean.toString(skyShuffle));
        p.setProperty("skyEverywhere", Boolean.toString(skyEverywhere));
        p.setProperty("weather", weather.name());
        p.setProperty("weatherAmount", Float.toString(weatherAmount));
        p.setProperty("customTop", String.format("#%06X", customTop & 0xFFFFFF));
        p.setProperty("customHorizon", String.format("#%06X", customHorizon & 0xFFFFFF));
        p.setProperty("customLight1", String.format("#%06X", customLight1 & 0xFFFFFF));
        p.setProperty("customLight2", String.format("#%06X", customLight2 & 0xFFFFFF));
        p.setProperty("customWeather", customWeather);
        p.setProperty("skyWords", Boolean.toString(skyWords));
        p.setProperty("killFx", Boolean.toString(killFx));
        p.setProperty("killFxId", killFxId);
        p.setProperty("killFxStrength", Float.toString(killFxStrength));
        p.setProperty("killFxSpeed", Float.toString(killFxSpeed));
        p.setProperty("killFxCustomColor", Boolean.toString(killFxCustomColor));
        p.setProperty("killFxColor", String.format("#%06X", killFxColor & 0xFFFFFF));
        p.setProperty("killFxTargets", killFxTargets.name());
        p.setProperty("cosmetics", Boolean.toString(cosmetics));
        p.setProperty("cosHead", cosHead);
        p.setProperty("cosFace", cosFace);
        p.setProperty("cosBack", cosBack);
        p.setProperty("cosShoulder", cosShoulder);
        p.setProperty("cosPet", cosPet);
        p.setProperty("cosSize", Float.toString(cosSize));
        p.setProperty("cosTint", Boolean.toString(cosTint));
        p.setProperty("cosColor", String.format("#%06X", cosColor & 0xFFFFFF));
        p.setProperty("cosFirstPersonPet", Boolean.toString(cosFirstPersonPet));
        p.setProperty("spotifyEnabled", Boolean.toString(spotifyEnabled));
        p.setProperty("spotifyClientId", spotifyClientId);
        p.setProperty("accentMode", accentMode.name());
        p.setProperty("accent", Integer.toString(accentPreset));
        p.setProperty("customAccent", String.format("#%06X", customAccent & 0xFFFFFF));
        p.setProperty("perfMode", perfMode.name());
        p.setProperty("pollIntervalMs", Integer.toString(pollIntervalMs));
        p.setProperty("lyricOffsetMs", Integer.toString(lyricOffsetMs));
        p.setProperty("skyQuality", Integer.toString(skyQuality));
        p.setProperty("lyricsHud", Boolean.toString(lyricsHud));
        p.setProperty("lyricsX", Float.toString(lyricsX)); p.setProperty("lyricsY", Float.toString(lyricsY));
        p.setProperty("lyricsScale", Float.toString(lyricsScale)); p.setProperty("lyricsOpacity", Float.toString(lyricsOpacity));
        p.setProperty("lyricsBackdrop", Boolean.toString(lyricsBackdrop)); p.setProperty("lyricsNext", Boolean.toString(lyricsNext));
        // Legacy 0.1 key kept so downgrading does not lose the HUD toggle.
        p.setProperty("miniHud", Boolean.toString(hudMode != HudMode.OFF));
    }

    // ------------------------------------------------------------------ helpers

    private static long parseColor(String s, long fb) {
        if (s == null) return fb;
        String t = s.trim();
        if (t.startsWith("#")) t = t.substring(1);
        try { return 0xFF000000L | Long.parseLong(t, 16); } catch (NumberFormatException e) { return fb; }
    }

    private static boolean getb(Properties p, String k, boolean d) {
        String v = p.getProperty(k);
        return v == null ? d : Boolean.parseBoolean(v.trim());
    }

    private static int geti(Properties p, String k, int d) {
        try { return Integer.parseInt(p.getProperty(k, Integer.toString(d)).trim()); } catch (NumberFormatException e) { return d; }
    }

    private static float getf(Properties p, String k, float d) {
        try {
            float f = Float.parseFloat(p.getProperty(k, Float.toString(d)).trim());
            return Float.isFinite(f) ? f : d;
        } catch (NumberFormatException e) { return d; }
    }

    private static <E extends Enum<E>> E gete(Properties p, String k, E d) {
        String v = p.getProperty(k);
        if (v == null) return d;
        try { return Enum.valueOf(d.getDeclaringClass(), v.trim().toUpperCase()); } catch (IllegalArgumentException e) { return d; }
    }

    private static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
    private static int clamp(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }
}
