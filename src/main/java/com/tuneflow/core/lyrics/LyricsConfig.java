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
    public static final int SCHEMA = 1;

    public enum Place { BOTTOM, MIDDLE, TOP, CUSTOM }
    public enum Align { CENTER, LEFT, RIGHT }
    public enum Anim { KARAOKE, SLIDE, FADE, POP, MINIMAL }
    public enum Corner { SQUARE, ROUNDED, PILL }
    public enum Group { ALL, POSITION, SIZE, LINES, COLORS, BACKGROUND, TEXT, ANIMATION, SYNC, BEHAVIOUR }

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

    /** Why the last load fell back to defaults ("" when it did not). */
    public transient String loadNote = "";

    public void normalize() {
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
            case SYNC -> syncMs = d.syncMs;
        }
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
