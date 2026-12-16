package com.tuneflow.client.render3d;

import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.lyrics.LyricsConfig;

/** Smoke-test stand-in: the real renderer needs live Minecraft world-render APIs (checked by the CI build instead). */
public final class LyricsWorld3D {
    public static volatile boolean failed;
    public static volatile int lastItems, lastSubmits;
    public static volatile String lastError = "";
    public static int fed;
    public static void feed(boolean visible, String key, Lyrics ly, long posMs, boolean playing) { fed++; }
    public static boolean owns(LyricsConfig c, LyricsService.State st) { return false; }
    public static void reset() { }
    public static void reanchor() { }
}
