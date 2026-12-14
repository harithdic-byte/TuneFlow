package com.tuneflow.client;

import com.tuneflow.client.gui.SettingsScreen;
import com.tuneflow.client.hud.HudView;
import com.tuneflow.client.hud.SkyOverlay;
import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.client.net.LyricsService;
import com.tuneflow.client.net.SpotifyService;
import com.tuneflow.client.fx.WorldFx;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.PlaybackClock;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyModel;
import com.tuneflow.core.sky.SkyTint;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** Shared state + the per-frame render entry point. Everything risky is wrapped so the game can never crash from here. */
public final class TuneFlowRuntime {
    private static final Logger LOG = LoggerFactory.getLogger("TuneFlow");

    public static volatile TuneFlowSettings settings = new TuneFlowSettings();
    public static final AtomicReference<TrackSnapshot> TRACK = new AtomicReference<>(TrackSnapshot.disconnected());
    public static final HudView LIVE = new HudView();
    public static final com.tuneflow.client.hud.LyricsHud LYRICS_HUD = new com.tuneflow.client.hud.LyricsHud();
    public static final SkyModel SKY = new SkyModel();
    public static final SkyOverlay SKY_OVERLAY = new SkyOverlay();
    public static final PerfGovernor PERF = new PerfGovernor();

    private static final PlaybackClock CLOCK = new PlaybackClock();
    private static TrackSnapshot lastSnap;
    private static String lastTrackKey;
    private static long lastNanos;
    private static double clockSec;
    private static int renderErrors;
    private static volatile boolean broken;

    private static Path configFile;
    private static volatile boolean dirty;
    private static long lastSaveNanos;

    private static ScheduledExecutorService poller;

    private TuneFlowRuntime() {}

    // ------------------------------------------------------------------ lifecycle

    public static void init(Path configDir) {
        configFile = configDir.resolve("tuneflow.properties");
        settings = TuneFlowSettings.load(configFile);
        SpotifyService.init(configDir);
        poller = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "TuneFlow-Poller");
            t.setDaemon(true);
            return t;
        });
        poller.schedule(TuneFlowRuntime::poll, 0, TimeUnit.MILLISECONDS);
    }

    private static volatile boolean fromBridge = true;

    private static final com.tuneflow.core.media.PollPlanner PLANNER = new com.tuneflow.core.media.PollPlanner();
    private static volatile boolean bridgeHadTrack;

    private static void poll() {
        long delay = settings.pollIntervalMs;
        try {
            // The Android companion reads the real MediaSession, so it works with free Spotify accounts. It is asked FIRST.
            // The Spotify Web API (optional) is only a fallback: for free accounts it often answers "204 nothing playing"
            // while a song is audibly playing, which used to hide the companion's data.
            boolean webFallback = settings.spotifyEnabled && SpotifyService.loggedIn() && !bridgeHadTrack;
            TrackSnapshot t = BridgeApi.readNowPlaying(PLANNER.waitMs(BridgeApi.pushCapable(), webFallback));
            delay = PLANNER.delayAfter(BridgeApi.lastRequestOk(), BridgeApi.pushCapable(), settings.pollIntervalMs);
            fromBridge = t.hasTrack();
            bridgeHadTrack = t.hasTrack();
            if (!t.hasTrack() && settings.spotifyEnabled && SpotifyService.loggedIn()) {
                TrackSnapshot w = SpotifyService.read();
                if (w != null && w.hasTrack()) { t = w; fromBridge = false; delay = Math.max(delay, 2000); }
            }
            TRACK.set(t);
            LyricsService.requestFor(t);
        } catch (Throwable e) {
            delay = 1000;
        } finally {
            try { poller.schedule(TuneFlowRuntime::poll, delay, TimeUnit.MILLISECONDS); } catch (Throwable ignored) { }
        }
    }

    /** Media control: Spotify when logged in and enabled, otherwise the Android bridge. */
    public static void control(String action) {
        if (!fromBridge && settings.spotifyEnabled && SpotifyService.loggedIn()) SpotifyService.control(action);
        else BridgeApi.control(action);
    }

    // ------------------------------------------------------------------ settings persistence

    public static void markDirty() { dirty = true; }

    /** Call from the client tick: writes at most every 2 seconds. */
    public static void autosave() {
        if (!dirty) return;
        long now = System.nanoTime();
        if (now - lastSaveNanos < 2_000_000_000L) return;
        saveNow();
    }

    public static void saveNow() {
        if (configFile == null) return;
        lastSaveNanos = System.nanoTime();
        dirty = false;
        try {
            settings.normalize();
            settings.save(configFile);
        } catch (Throwable e) {
            LOG.warn("Could not save TuneFlow settings: {}", e.toString());
        }
    }

    // ------------------------------------------------------------------ per-frame

    public static long positionMs() { return CLOCK.positionMs(System.nanoTime()); }

    public static void renderHud(DrawContext ctx) {
        if (broken) return;
        try {
            render(ctx);
        } catch (Throwable e) {
            if (++renderErrors <= 3) LOG.error("TuneFlow HUD render failed", e);
            if (renderErrors >= 5) { // stop rendering rather than spam errors / risk the frame
                broken = true;
                SkyTint.mix = 0f;
                LOG.error("TuneFlow overlay disabled for this session after repeated errors.");
            }
        }
    }

    private static void render(DrawContext ctx) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 1f / 60f : (now - lastNanos) / 1_000_000_000f;
        lastNanos = now;
        PERF.frame(dt);
        dt = Math.min(dt, 0.25f);
        clockSec += dt;

        MinecraftClient mc = MinecraftClient.getInstance();
        WorldFx.INSTANCE.tickClock(clockSec);
        if (mc.currentScreen instanceof SettingsScreen) return; // the settings screen draws its own live preview

        TrackSnapshot t = TRACK.get();
        if (t != lastSnap) { CLOCK.update(t, now); lastSnap = t; }
        TuneFlowSettings s = settings;
        PerfGovernor.Level perf = PERF.level(s.perfMode);
        Lyrics lyrics = LyricsService.current();
        int sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        long pos = CLOCK.positionMs(now);
        long lyricPos = pos - s.lyricOffsetMs;

        LIVE.tick(dt, t, !lyrics.isEmpty(), s, perf, false);

        var player = mc.player;
        var world = mc.world;
        String key = t.key();
        if (!key.equals(lastTrackKey)) {
            if (s.skyShuffle && lastTrackKey != null && !key.isEmpty()) {
                s.skyPreset = com.tuneflow.core.sky.SkyPreset.shuffle(s.skyPreset, now).id;
                markDirty();
            }
            lastTrackKey = key;
        }
        if (player != null && world != null && (s.skyAlways || t.hasTrack())) {
            SkyModel.State st = SKY.update(dt, world.getTimeOfDay(), world.getRainGradient(1f), player.getPitch(),
                world.isSkyVisible(player.getBlockPos()), LIVE.accent(), LIVE.secondary(), LIVE.beat(), clockSec, s, perf);
            if (!com.tuneflow.client.render3d.World3D.skyActive()) // the 2D sky is only the crash fallback; the 3D sky is drawn in the world
                SKY_OVERLAY.drawEffects(ctx, sw, sh, SKY, st, player.getYaw(), player.getPitch(),
                    LIVE.accent(), LIVE.secondary(), clockSec, perf, s);
            SKY_OVERLAY.drawSkyLyrics(ctx, sw, sh, st, lyrics, lyricPos, s, LIVE.accent(), dt);
        } else {
            SKY.disable();
        }

        if (player != null && world != null) {
            WorldFx.INSTANCE.render(ctx, sw, sh, clockSec, dt, s, perf); // kill effects + in-world cosmetics
        }

        LYRICS_HUD.draw(ctx, sw, sh, t.hasTrack() ? t.key() : "", LyricsService.state(), lyricPos, s, LIVE.accent(), dt);
        LIVE.draw(ctx, sw, sh, pos, CLOCK.durationMs(), lyrics, LyricsService.status(), s, perf);
        autosave();
    }
}
