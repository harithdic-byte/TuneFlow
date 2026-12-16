package com.tuneflow.client.gui;

import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.client.hud.HudView;
import com.tuneflow.client.hud.SkyOverlay;
import com.tuneflow.client.hud.Ui;
import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.client.net.LyricsService;
import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.anim.Spring;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.LrcParser;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyModel;
import com.tuneflow.core.sky.SkyPreset;
import com.tuneflow.core.cosmetic.Cosmetics;
import com.tuneflow.core.fx.KillEffect;
import com.tuneflow.client.fx.CosmeticArt;
import com.tuneflow.client.fx.KillFxScene;
import com.tuneflow.client.fx.WorldFx;
import com.tuneflow.client.net.SpotifyService;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.input.KeyInput;
import net.minecraft.text.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Animated settings panel. Everything is drawn by hand (no vanilla widgets), so it only needs the Screen
 * overrides confirmed in the 1.21.11 jars: render, renderBackground, shouldPause, close, mouseClicked(Click,..),
 * mouseDragged(Click,..), mouseReleased(Click), mouseScrolled, keyPressed(KeyInput).
 * While open it shows the real HUD (and sky effects on the Sky tab) live with a demo track, so every
 * slider can be judged immediately, even with no phone connected.
 */
public final class SettingsScreen extends Screen {
    private static final int PW = 440, PH = 262, HEADER = 28, SIDE = 96, ROW_GAP = 3, TAB_PITCH = 18, TAB_H = 17, PV_H = 100;
    private static final int GLFW_KEY_K = 75;

    private enum Tab {
        HUD("Music Display"), ANIMATION("Animation"), SKY("Sky"), KILL_FX("Kill FX"), COSMETICS("Cosmetics"), SPOTIFY("Spotify"),
        LYRICS("Lyrics"), SYNC("Sync"), COLORS("Colors"), PERFORMANCE("Performance"), PLAYER("Advanced");
        final String label;
        Tab(String l) { label = l; }
    }

    private final TuneFlowSettings s = TuneFlowRuntime.settings;
    private final HudView preview = new HudView();
    private final SkyModel skyModel = new SkyModel();
    private final SkyOverlay skyOverlay = new SkyOverlay();

    private final Spring open = Spring.soft(0f, 170f, 0.82f);
    private final Spring pill = Spring.critical(0f, 300f);
    private boolean closing;
    private Tab tab = Tab.HUD;
    private List<Row> rows = new ArrayList<>();
    private float scroll, scrollTarget, tabFade = 1f;
    private Row dragging;

    private long lastNanos;
    private double time;
    private float replayTimer;
    private int demoSong;
    private final long demoStart = System.nanoTime();
    private static final String[][] DEMO = {
        { "Midnight Skyline", "TuneFlow Demo" }, { "Aurora Drive", "Northern Echo" }, { "Paper Moons", "Lumen" } };
    private final Lyrics demoLyrics = buildDemoLyrics();

    // last frame's panel transform (for mouse mapping)
    private float panelX, panelY, panelScale = 1f;

    public SettingsScreen() {
        super(Text.literal("TuneFlow"));
        pill.snap(0f);
        rows = buildRows(tab);
    }

    @Override public boolean shouldPause() { return false; }

    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float deltaTicks) {
        // intentionally empty: we draw our own dim; avoids vanilla's blur being applied twice in one frame
    }

    @Override public void close() {
        if (!closing) { closing = true; open.target = 0f; }
    }

    private void finishClose() {
        TuneFlowRuntime.saveNow();
        super.close();
    }

    // ------------------------------------------------------------------ rendering

    @Override
    public void render(DrawContext c, int mouseX, int mouseY, float deltaTicks) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 1f / 60f : Math.min(0.1f, (now - lastNanos) / 1_000_000_000f);
        lastNanos = now;
        time += dt;
        if (!closing) open.target = 1f;
        open.update(dt);
        if (closing && open.value < 0.02f) { finishClose(); return; }
        float oe = Easing.clamp01(open.value);

        // scroll + tab animations
        scroll = Easing.damp(scroll, scrollTarget, 16f, dt);
        tabFade = Math.min(1f, tabFade + dt / 0.22f);
        pill.update(dt);
        if (replayTimer > 0f) replayTimer -= dt;

        // dim
        c.fill(0, 0, width, height, Argb.of(Math.round(120 * oe), 4, 7, 12));

        // live previews (behind the panel)
        PerfGovernor.Level perf = PerfGovernor.Level.FULL;
        long demoPos = (System.nanoTime() - demoStart) / 1_000_000L;
        TrackSnapshot demo = replayTimer > 0f ? TrackSnapshot.disconnected() : demoTrack(demoPos);
        preview.tick(dt, demo, true, s, perf, replayTimer <= 0f);
        if (tab == Tab.SKY && s.skyEffects) {
            SkyModel.State st = skyModel.update(dt, 18000, 0f, -80f, true, preview.accent(), preview.secondary(),
                preview.beat(), time, s, perf);
            skyOverlay.drawEffects(c, width, height, skyModel, st, (float) (time * 6.0), -80f,
                preview.accent(), preview.secondary(), time, perf, s);
        }
        preview.draw(c, width, height, demoPos % 214_000L, 214_000L, demoLyrics, LyricsService.Status.READY, s, perf);

        // panel transform
        float fit = Math.min(1f, Math.min((width - 12f) / PW, (height - 12f) / PH));
        panelScale = fit * (0.94f + 0.06f * oe);
        panelX = (width - PW * panelScale) / 2f;
        panelY = (height - PH * panelScale) / 2f + (1f - oe) * 10f;
        double lx = toLocalX(mouseX), ly = toLocalY(mouseY);

        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(panelX, panelY);
        m.scale(panelScale, panelScale);
        try {
            drawPanel(c, lx, ly, oe, dt);
        } finally {
            m.popMatrix();
        }
    }

    private double toLocalX(double mx) { return (mx - panelX) / panelScale; }
    private double toLocalY(double my) { return (my - panelY) / panelScale; }

    private int accent() { return Argb.opaque(preview.accent()); }

    private void drawPanel(DrawContext c, double lx, double ly, float oe, float dt) {
        int acc = accent();
        Ui.glow(c, 0, 0, PW, PH, 6, acc, 0.5f * oe);
        Ui.roundRect(c, 0, 0, PW, PH, 6, Argb.mulAlpha(0xFF0E141C, 0.96f * oe));
        Ui.roundRect(c, 0, 0, SIDE, PH, 6, Argb.mulAlpha(0xFF0A0F15, 0.9f * oe));
        Ui.roundBorder(c, 0, 0, PW, PH, 6, Argb.mulAlpha(acc, 0.5f * oe));

        // header
        Ui.text(c, "TUNEFLOW", 12, 10, Argb.mulAlpha(0xFFFFFFFF, oe), true);
        c.fill(12, 21, 12 + Ui.textWidth("TUNEFLOW"), 22, Argb.mulAlpha(acc, oe));
        var link = TuneFlowRuntime.LINK;
        boolean on = link.link() == com.tuneflow.core.media.LinkState.CONNECTED;
        String status = on ? "Companion connected - " + link.play().name().toLowerCase()
            : Ui.fit(link.link().name().toLowerCase().replace('_', ' ') + ": " + BridgeApi.status(), 210);
        int dot = on ? 0xFF71E6A1 : 0xFF7F8FA0;
        Ui.textRight(c, status, PW - 30, 10, Argb.mulAlpha(0xFFB8C6D3, oe), false);
        int sx = PW - 30 - Ui.textWidth(status) - 9;
        c.fill(sx, 12, sx + 5, 17, Argb.mulAlpha(dot, oe * (on ? 1f : 0.7f)));
        boolean closeHot = inside(lx, ly, PW - 22, 5, 16, 16);
        Ui.roundRect(c, PW - 22, 5, 16, 16, 3, Argb.mulAlpha(closeHot ? 0xFFFF5A5F : 0xFFFFFFFF, closeHot ? 0.35f : 0.08f));
        Ui.textCentered(c, "x", PW - 14, 9, Argb.mulAlpha(0xFFFFFFFF, oe), false);

        // sidebar tabs
        Tab[] tabs = Tab.values();
        pill.target = tab.ordinal() * (float) TAB_PITCH;
        int py = HEADER + 10 + Math.round(pill.value);
        Ui.roundRect(c, 6, py, SIDE - 12, TAB_H, 4, Argb.mulAlpha(acc, 0.20f * oe));
        c.fill(6, py + 3, 8, py + TAB_H - 3, Argb.mulAlpha(acc, oe));
        for (Tab t : tabs) {
            int ty = HEADER + 10 + t.ordinal() * TAB_PITCH;
            boolean hot = inside(lx, ly, 6, ty, SIDE - 12, TAB_H);
            int col = t == tab ? 0xFFFFFFFF : (hot ? 0xFFDCE6EE : 0xFF8FA0B0);
            Ui.text(c, t.label, 16, ty + 4, Argb.mulAlpha(col, oe), t == tab);
        }
        Ui.text(c, "K / /tuneflow", 10, PH - 12, Argb.mulAlpha(0xFF5C6B7A, oe), false);

        // content viewport
        final int pv = pinned() ? PV_H + 4 : 0;
        final int vx = SIDE + 8, vy = HEADER + 4 + pv, vw = PW - SIDE - 16, vh = PH - HEADER - 10 - pv;
        if (pv > 0) drawLyricsPreview(c, vx, HEADER + 4, vw, PV_H, oe, dt);
        float total = 0;
        for (Row r : rows) total += r.h + ROW_GAP;
        float maxScroll = Math.max(0f, total - vh);
        scrollTarget = Math.max(0f, Math.min(maxScroll, scrollTarget));
        float fade = Easing.outCubic(tabFade) * oe;
        float slideX = (1f - Easing.outCubic(tabFade)) * 12f;

        c.enableScissor(vx - 2, vy, vx + vw + 2, vy + vh);
        float yy = vy - scroll;
        for (Row r : rows) {
            int ry = Math.round(yy);
            if (ry + r.h >= vy && ry <= vy + vh) {
                boolean hot = inside(lx, ly, vx, ry, vw, r.h) && ly >= vy && ly <= vy + vh;
                r.hover = Easing.damp(r.hover, hot ? 1f : 0f, 18f, dt);
                int rx = vx + Math.round(slideX);
                Ui.roundRect(c, rx, ry, vw, r.h, 3, Argb.of(Math.round((16 + 26 * r.hover) * fade), 255, 255, 255));
                r.draw(c, rx, ry, vw, fade, dt, acc);
            }
            yy += r.h + ROW_GAP;
        }
        c.disableScissor();
        if (maxScroll > 1f) {
            int bh = Math.max(16, Math.round(vh * vh / total));
            int by = vy + Math.round((vh - bh) * (scroll / maxScroll));
            c.fill(PW - 6, by, PW - 4, by + bh, Argb.mulAlpha(acc, 0.55f * oe));
        }
    }

    private static boolean inside(double x, double y, int rx, int ry, int rw, int rh) {
        return x >= rx && x < rx + rw && y >= ry && y < ry + rh;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(Click click, boolean doubled) {
        if (closing) return true;
        double lx = toLocalX(click.x()), ly = toLocalY(click.y());
        if (click.button() != 0) return true;
        if (lx < 0 || ly < 0 || lx > PW || ly > PH) { close(); return true; }
        if (inside(lx, ly, PW - 22, 5, 16, 16)) { close(); return true; }
        for (Tab t : Tab.values()) {
            if (inside(lx, ly, 6, HEADER + 10 + t.ordinal() * TAB_PITCH, SIDE - 12, TAB_H)) {
                if (t != tab) { tab = t; rows = buildRows(t); scroll = 0; scrollTarget = 0; tabFade = 0f; }
                return true;
            }
        }
        final int pv = pinned() ? PV_H + 4 : 0;
        final int vx = SIDE + 8, vy = HEADER + 4 + pv, vw = PW - SIDE - 16, vh = PH - HEADER - 10 - pv;
        if (ly >= vy && ly <= vy + vh) {
            float yy = vy - scroll;
            for (Row r : rows) {
                int ry = Math.round(yy);
                if (inside(lx, ly, vx, ry, vw, r.h)) {
                    if (r.click(lx, ly, vx, ry, vw)) { if (r.draggable()) dragging = r; changed(); }
                    return true;
                }
                yy += r.h + ROW_GAP;
            }
        }
        return true;
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
        if (dragging != null) {
            final int vx = SIDE + 8, vw = PW - SIDE - 16;
            dragging.drag(toLocalX(click.x()), vx, vw);
            dragging.dragBy(offsetX, offsetY);
            changed();
            return true;
        }
        return super.mouseDragged(click, offsetX, offsetY);
    }

    @Override
    public boolean mouseReleased(Click click) {
        dragging = null;
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
        scrollTarget -= (float) verticalAmount * 26f;
        return true;
    }

    @Override
    public boolean keyPressed(KeyInput input) {
        if (input.key() == GLFW_KEY_K) { close(); return true; }
        return super.keyPressed(input);
    }

    private void changed() {
        s.normalize();
        TuneFlowRuntime.lyrics.normalize();
        TuneFlowRuntime.markDirty();
        TuneFlowRuntime.markLyricsDirty();
    }

    // ------------------------------------------------------------------ demo data

    private TrackSnapshot demoTrack(long posMs) {
        TrackSnapshot t = TrackSnapshot.demo(posMs);
        t.title = DEMO[demoSong % DEMO.length][0];
        t.artist = DEMO[demoSong % DEMO.length][1];
        return t;
    }

    private static Lyrics buildDemoLyrics() {
        String[] lines = {
            "City lights are drifting through the rain", "Every heartbeat paints the sky in blue",
            "Hold the night a little longer", "I will find my way to you",
            "Echoes in the silver air", "Carry every dream we knew" };
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 46; i++) {
            long ms = 3000L + i * 4500L;
            sb.append(String.format("[%02d:%02d.%02d]%s%n", ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10, lines[i % lines.length]));
        }
        return LrcParser.parse(sb.toString());
    }

    // ------------------------------------------------------------------ rows

    private List<Row> buildRows(Tab t) {
        List<Row> r = new ArrayList<>();
        switch (t) {
            case HUD -> {
                r.add(choice("Mode", TuneFlowSettings.HudMode.values(), () -> s.hudMode, v -> s.hudMode = v));
                r.add(choice("Position", TuneFlowSettings.Anchor.values(), () -> s.anchor, v -> s.anchor = v));
                r.add(choice("Layout", TuneFlowSettings.Layout.values(), () -> s.layout, v -> s.layout = v));
                r.add(choice("Style", TuneFlowSettings.Style.values(), () -> s.style, v -> s.style = v));
                r.add(slider("Scale", 0.6f, 1.8f, 0.05f, () -> s.hudScale, v -> s.hudScale = v, v -> String.format("%.2fx", v)));
                r.add(slider("Opacity", 0.3f, 1f, 0.05f, () -> s.hudOpacity, v -> s.hudOpacity = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Offset X", 0, 200, 1, () -> (float) s.offsetX, v -> s.offsetX = Math.round(v), v -> Math.round(v) + " px"));
                r.add(slider("Offset Y", 0, 200, 1, () -> (float) s.offsetY, v -> s.offsetY = Math.round(v), v -> Math.round(v) + " px"));
                r.add(slider("Auto-hide after", 2, 30, 1, () -> s.autoHideSec, v -> s.autoHideSec = v, v -> Math.round(v) + " s"));
                r.add(slider("Corner radius", 0, 6, 1, () -> (float) s.cornerRadius, v -> s.cornerRadius = Math.round(v), v -> Math.round(v) + " px"));
                r.add(toggle("Album cover", () -> s.showCover, v -> s.showCover = v));
                r.add(toggle("Progress bar", () -> s.showProgress, v -> s.showProgress = v));
                r.add(toggle("Equalizer bars", () -> s.showEqualizer, v -> s.showEqualizer = v));
                r.add(info("Lyrics HUD", () -> "see the Lyrics tab"));
                r.add(toggle("Lyrics inside song card (when HUD off)", () -> s.showLyrics, v -> s.showLyrics = v));
                r.add(slider("Lyric lines", 1, 3, 1, () -> (float) s.lyricRows, v -> s.lyricRows = Math.round(v), v -> Integer.toString(Math.round(v))));
                r.add(toggle("Glow", () -> s.glow, v -> s.glow = v));
            }
            case ANIMATION -> {
                r.add(choice("Enter / exit", TuneFlowSettings.EnterAnim.values(), () -> s.enterAnim, v -> s.enterAnim = v));
                r.add(choice("Song change", TuneFlowSettings.SongAnim.values(), () -> s.songAnim, v -> s.songAnim = v));
                r.add(slider("Speed", 0.5f, 2f, 0.1f, () -> s.animSpeed, v -> s.animSpeed = v, v -> String.format("%.1fx", v)));
                r.add(toggle("Reduced motion", () -> s.reducedMotion, v -> s.reducedMotion = v));
                r.add(button("Replay enter / exit", () -> replayTimer = 0.9f));
                r.add(button("Simulate next song", () -> demoSong++));
            }
            case SKY -> {
                r.add(toggle("Sky effects", () -> s.skyEffects, v -> s.skyEffects = v));
                r.add(new PresetRow());
                r.add(info("About", () -> Ui.fit(SkyPreset.byId(s.skyPreset).desc, 170)));
                r.add(button("Random sky", () -> s.skyPreset = SkyPreset.shuffle(s.skyPreset, System.nanoTime()).id));
                r.add(toggle("New song, new sky", () -> s.skyShuffle, v -> s.skyShuffle = v));
                r.add(slider("Sky strength", 0.1f, 1f, 0.05f, () -> s.skyStrength, v -> s.skyStrength = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Animation speed", 0.2f, 3f, 0.1f, () -> s.skySpeed, v -> s.skySpeed = v, v -> String.format("%.1fx", v)));
                r.add(slider("3D sky detail", 0, 3, 1, () -> (float) s.skyQuality, v -> s.skyQuality = Math.round(v), v -> new String[] { "Auto", "Low", "Medium", "High" }[Math.round(v)]));
                r.add(toggle("Show without music", () -> s.skyAlways, v -> s.skyAlways = v));
                r.add(toggle("Also during the day", () -> s.skyDay, v -> s.skyDay = v));
                r.add(toggle("Everywhere (faint when not looking up)", () -> s.skyEverywhere, v -> s.skyEverywhere = v));
                r.add(choice("Weather", TuneFlowSettings.SkyPresetWeather.values(), () -> s.weather, v -> s.weather = v));
                r.add(slider("Weather amount", 0, 1, 0.05f, () -> s.weatherAmount, v -> s.weatherAmount = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Horizon tint", 0, 1, 0.05f, () -> s.skyTint, v -> s.skyTint = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Aurora", 0, 1, 0.05f, () -> s.aurora, v -> s.aurora = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Stars", 0, 1, 0.05f, () -> s.stars, v -> s.stars = v, v -> Math.round(v * 100) + "%"));
                r.add(toggle("Pulse with music", () -> s.skyPulse, v -> s.skyPulse = v));
                r.add(toggle("Sky lyrics (look up)", () -> s.skyLyrics, v -> s.skyLyrics = v));
                r.add(info("Custom sky", () -> "pick 'Custom sky' above, then edit:"));
                r.add(choice("Edit colour", CustomTarget.values(), () -> customTarget, v -> customTarget = v));
                r.add(slider("Red", 0, 255, 1, () -> (float) ((customGet() >> 16) & 255), v -> customSet(0, v), v -> Integer.toString(Math.round(v))));
                r.add(slider("Green", 0, 255, 1, () -> (float) ((customGet() >> 8) & 255), v -> customSet(1, v), v -> Integer.toString(Math.round(v))));
                r.add(slider("Blue", 0, 255, 1, () -> (float) (customGet() & 255), v -> customSet(2, v), v -> Integer.toString(Math.round(v))));
                r.add(choice("Custom weather", CustomWeather.values(), () -> CustomWeather.of(s.customWeather), v -> s.customWeather = v.name()));
            }
            case KILL_FX -> {
                r.add(toggle("Kill effects", () -> s.killFx, v -> s.killFx = v));
                r.add(new FxChoiceRow());
                r.add(new KillPreviewRow());
                r.add(slider("Strength", 0.2f, 1.5f, 0.05f, () -> s.killFxStrength, v -> s.killFxStrength = v, v -> Math.round(v * 100) + "%"));
                r.add(slider("Speed", 0.5f, 2f, 0.1f, () -> s.killFxSpeed, v -> s.killFxSpeed = v, v -> String.format("%.1fx", v)));
                r.add(choice("Triggers on", TuneFlowSettings.KillTargets.values(), () -> s.killFxTargets, v -> s.killFxTargets = v));
                r.add(toggle("Custom colour", () -> s.killFxCustomColor, v -> s.killFxCustomColor = v));
                rgb(r, () -> s.killFxColor, v -> { s.killFxColor = v; s.killFxCustomColor = true; });
                r.add(button("Play in world (closes menu)", () -> { WorldFx.INSTANCE.schedulePreview(0.6); close(); }));
                r.add(info("Real kills", () -> "effect plays where your victim dies"));
            }
            case COSMETICS -> {
                r.add(toggle("Cosmetics", () -> s.cosmetics, v -> s.cosmetics = v));
                r.add(new CosPreviewRow());
                r.add(new SlotRow("Head", Cosmetics.Slot.HEAD, () -> s.cosHead, v -> s.cosHead = v));
                r.add(new SlotRow("Face", Cosmetics.Slot.FACE, () -> s.cosFace, v -> s.cosFace = v));
                r.add(new SlotRow("Back", Cosmetics.Slot.BACK, () -> s.cosBack, v -> s.cosBack = v));
                r.add(new SlotRow("Shoulder", Cosmetics.Slot.SHOULDER, () -> s.cosShoulder, v -> s.cosShoulder = v));
                r.add(new SlotRow("Pet", Cosmetics.Slot.PET, () -> s.cosPet, v -> s.cosPet = v));
                r.add(slider("Size", 0.5f, 2f, 0.05f, () -> s.cosSize, v -> s.cosSize = v, v -> String.format("%.2fx", v)));
                r.add(toggle("Tint main colour", () -> s.cosTint, v -> s.cosTint = v));
                rgb(r, () -> s.cosColor, v -> { s.cosColor = v; s.cosTint = true; });
                r.add(toggle("Pet in first person", () -> s.cosFirstPersonPet, v -> s.cosFirstPersonPet = v));
                r.add(button("Remove all", () -> { s.cosHead = ""; s.cosFace = ""; s.cosBack = ""; s.cosShoulder = ""; s.cosPet = ""; }));
                r.add(info("Visible", () -> "head/back/face: third person (F5); pet: always"));
            }
            case SPOTIFY -> {
                r.add(header("Connection (Android companion)"));
                r.add(info("Link", () -> TuneFlowRuntime.LINK.link().name().toLowerCase().replace('_', ' ')));
                r.add(info("Playback", () -> TuneFlowRuntime.LINK.play().name().toLowerCase()));
                r.add(info("Detail", () -> Ui.fit(BridgeApi.status(), 175)));
                r.add(info("Requests ok / failed", () -> TuneFlowRuntime.LINK.okCount() + " / " + TuneFlowRuntime.LINK.failCount()));
                r.add(info("Reconnects / outages", () -> TuneFlowRuntime.LINK.reconnects() + " / " + TuneFlowRuntime.LINK.outages()));
                r.add(info("Last error", () -> { String e = TuneFlowRuntime.LINK.lastError(); return e.isEmpty() ? "-" : Ui.fit(e, 175); }));
                r.add(header("Web API (optional, Premium controls)"));
                r.add(info("Default source", () -> "Android companion (free accounts OK)"));
                r.add(toggle("Spotify Web API (optional)", () -> s.spotifyEnabled, v -> s.spotifyEnabled = v));
                r.add(info("Status", () -> SpotifyService.status().name().toLowerCase().replace('_', ' ')));
                r.add(info("Message", () -> Ui.fit(SpotifyService.message().isEmpty() ? "-" : SpotifyService.message(), 175)));
                r.add(info("Client ID", () -> s.spotifyClientId.isEmpty() ? "not set (/tuneflow spotify clientid <id>)" : s.spotifyClientId.substring(0, Math.min(6, s.spotifyClientId.length())) + "..."));
                r.add(button("Log in with Spotify", SpotifyService::startLogin));
                r.add(button("Log out", SpotifyService::logout));
                r.add(info("Redirect URI", () -> Ui.fit(SpotifyService.REDIRECT, 175)));
                r.add(new ButtonsRow(new String[] { "Prev", "Play / Pause", "Next" },
                    new Runnable[] { () -> TuneFlowRuntime.control("previous"), () -> TuneFlowRuntime.control("play_pause"), () -> TuneFlowRuntime.control("next") }));
                r.add(info("Note", () -> "controls need Spotify Premium"));
                r.add(info("Note", () -> "reading the song works with free accounts"));
            }
            case COLORS -> {
                r.add(choice("Accent source", TuneFlowSettings.AccentMode.values(), () -> s.accentMode, v -> s.accentMode = v));
                r.add(new SwatchRow());
                r.add(slider("Custom red", 0, 255, 1, () -> (float) ((s.customAccent >> 16) & 255), v -> setCustom(0, v), v -> Integer.toString(Math.round(v))));
                r.add(slider("Custom green", 0, 255, 1, () -> (float) ((s.customAccent >> 8) & 255), v -> setCustom(1, v), v -> Integer.toString(Math.round(v))));
                r.add(slider("Custom blue", 0, 255, 1, () -> (float) (s.customAccent & 255), v -> setCustom(2, v), v -> Integer.toString(Math.round(v))));
                r.add(info("Custom colour", () -> Argb.toHex(s.customAccent)));
            }
            case PERFORMANCE -> {
                r.add(choice("Quality", TuneFlowSettings.PerfMode.values(), () -> s.perfMode, v -> s.perfMode = v));
                r.add(slider("Poll interval", 500, 5000, 250, () -> (float) s.pollIntervalMs, v -> s.pollIntervalMs = Math.round(v), v -> Math.round(v) + " ms"));
                r.add(info("Frame rate", () -> Math.round(TuneFlowRuntime.PERF.fps()) + " fps"));
                r.add(info("Auto level", () -> TuneFlowRuntime.PERF.level(TuneFlowSettings.PerfMode.AUTO).name()));
                r.add(button("Reset all settings", () -> { s.resetToDefaults(); rows = buildRows(tab); }));
            }
            case PLAYER -> {
                r.add(header("Diagnostics"));
                r.add(info("Companion", () -> Ui.fit(BridgeApi.status(), 175)));
                r.add(info("Link summary", () -> Ui.fit(TuneFlowRuntime.LINK.summary(System.currentTimeMillis()), 175)));
                r.add(info("Protocol", () -> BridgeApi.pushCapable() ? "push (long-poll), seq " + BridgeApi.lastSeq() : "polling (old companion)"));
                r.add(info("Now playing", () -> {
                    TrackSnapshot x = TuneFlowRuntime.TRACK.get();
                    return x.hasTrack() ? Ui.fit(x.displayTitle() + " - " + x.displayArtist(), 150) : "-";
                }));
                r.add(info("Lyrics", () -> {
                    var ls = LyricsService.state();
                    String why = ls.reason() == null || ls.reason().isEmpty() ? "" : " (" + ls.reason() + ")";
                    return Ui.fit(ls.status().name().toLowerCase() + why, 175);
                }));
                r.add(info("Stale answers dropped", () -> Long.toString(TuneFlowRuntime.LINK.staleDropped())));
                r.add(header("Latency (this session)"));
                for (String m : new String[] { "apk: event->send", "link: send->game", "game: receive->screen", "TOTAL: event->screen", "lyrics: network fetch", "lyrics: ready->screen" }) {
                    final String mm = m;
                    r.add(info(m, () -> { var st = TuneFlowRuntime.LATENCY.stats(mm); return st.count() == 0 ? "no samples yet" : "mean " + Math.round(st.mean()) + " / p95 " + st.p95() + " ms (n=" + st.count() + ")"; }));
                }
                r.add(header("Cache"));
                r.add(toggle("Lyrics disk cache", () -> TuneFlowRuntime.lyrics.cacheOnDisk, v -> TuneFlowRuntime.lyrics.cacheOnDisk = v));
                r.add(button("Clear lyrics cache", () -> LyricsService.clearCache()));
                r.add(new ButtonsRow(new String[] { "Prev", "Play / Pause", "Next" },
                    new Runnable[] { () -> TuneFlowRuntime.control("previous"), () -> TuneFlowRuntime.control("play_pause"), () -> TuneFlowRuntime.control("next") }));
            }
            case LYRICS -> lyricsRows(r);
            case SYNC -> syncRows(r);
        }
        return r;
    }


    // ------------------------------------------------------------------ Lyrics panel

    private boolean pinned() { return tab == Tab.LYRICS || tab == Tab.SYNC; }

    private final com.tuneflow.client.hud.LyricsHud lyricsPreviewHud = new com.tuneflow.client.hud.LyricsHud();
    private LyricsService.State demoState;

    /** Pinned live preview: the REAL LyricsHud drawn on a miniature 320x180 screen (same proportions as the game), with a hotbar stand-in. */
    private void drawLyricsPreview(DrawContext c, int x, int y, int w, int h, float oe, float dt) {
        var cfg = TuneFlowRuntime.lyrics;
        if (demoState == null) demoState = new LyricsService.State("demo", LyricsService.Status.READY, demoLyrics, java.util.List.of(), "", "demo");
        final int vsw = 320, vsh = 180;
        final float f = h / (float) vsh;
        final int bw = Math.round(vsw * f);
        Ui.roundRect(c, x, y, w, h, 4, Argb.mulAlpha(0xFF070B11, oe));
        int bx = x + 4, by = y;
        c.enableScissor(bx, by, bx + bw, by + h);
        Ui.vGradient(c, bx, by, bx + bw, by + h, Argb.mulAlpha(0xFF1B2A44, oe), Argb.mulAlpha(0xFF3B4A3A, oe));
        var m = c.getMatrices();
        m.pushMatrix();
        m.translate(bx, by);
        m.scale(f, f);
        c.fill(vsw / 2 - 91, vsh - 22, vsw / 2 + 91, vsh - 1, Argb.mulAlpha(0xFF101010, 0.75f * oe));    // hotbar stand-in
        c.fill(vsw / 2 - 91, vsh - 32, vsw / 2 - 10, vsh - 28, Argb.mulAlpha(0xFFB03030, 0.7f * oe));    // health bar stand-in
        long pos = (System.nanoTime() - demoStart) / 1_000_000L + 3000 + cfg.syncMs;
        try {
            if (cfg.render != com.tuneflow.core.lyrics.LyricsConfig.Render.HUD_2D) {
                c.fill(0, vsh * 3 / 5, vsw, vsh, Argb.mulAlpha(0xFF2C3B2A, 0.9f * oe));          // ground stand-in so depth reads
                preview3d.draw(c, vsw, vsh, "demo", demoLyrics, Math.floorMod(pos, 200_000L), cfg, dt);
            } else {
                lyricsPreviewHud.draw(c, vsw, vsh, "demo", demoState, Math.floorMod(pos, 200_000L), cfg, s, accent(), dt);
            }
        } finally {
            m.popMatrix();
            c.disableScissor();
        }
        int tx = bx + bw + 8;
        Ui.text(c, "LIVE PREVIEW", tx, y + 6, Argb.mulAlpha(accent(), oe), true);
        Ui.text(c, cfg.render != com.tuneflow.core.lyrics.LyricsConfig.Render.HUD_2D ? "3D scene, same math as game" : "2D HUD renderer", tx, y + 18, Argb.mulAlpha(0xFF8FA0B0, oe), false);
        Ui.text(c, "Sync: " + (cfg.syncMs > 0 ? "+" : "") + cfg.syncMs + " ms", tx, y + 34, Argb.mulAlpha(0xFFE4EDF4, oe), false);
        var st = LyricsService.state();
        Ui.text(c, "Now: " + Ui.fit(st.status().name().toLowerCase(), 110), tx, y + 46, Argb.mulAlpha(0xFFB8C6D3, oe), false);
        Ui.text(c, cfg.render != com.tuneflow.core.lyrics.LyricsConfig.Render.HUD_2D ? "projected; game uses GPU world pass" : "Drag the sliders below", tx, y + 66, Argb.mulAlpha(0xFF6B7B8C, oe), false);
    }

    private Row header(String text) { return new HeaderRow(text); }

    private Row color(String label, java.util.function.IntSupplier get, java.util.function.IntConsumer set) { return new ColorRow(label, get, set); }

    private void hud2dRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Lyrics HUD"));
        r.add(toggle("Enable lyrics", () -> L.enabled, v -> L.enabled = v));
        r.add(toggle("Show current line", () -> L.showCurrent, v -> L.showCurrent = v));
        r.add(toggle("Auto show when music starts", () -> L.autoShow, v -> L.autoShow = v));
        r.add(toggle("Hide when music stops / no track", () -> L.hideWhenNoTrack, v -> L.hideWhenNoTrack = v));
        r.add(toggle("Show while paused", () -> L.showWhenPaused, v -> L.showWhenPaused = v));
        r.add(toggle("Show status messages", () -> L.showStatus, v -> L.showStatus = v));
        r.add(toggle("Show unsynced lyrics (as text)", () -> L.allowPlain, v -> L.allowPlain = v));
        r.add(button("Show / hide now (manual)", () -> TuneFlowRuntime.toggleLyricsManual()));
        r.add(header("Position"));
        r.add(choice("Place", com.tuneflow.core.lyrics.LyricsConfig.Place.values(), () -> L.place, v -> L.place = v));
        r.add(slider("Horizontal (custom)", 0f, 1f, 0.01f, () -> L.x, v -> { L.x = v; L.place = com.tuneflow.core.lyrics.LyricsConfig.Place.CUSTOM; }, v -> Math.round(v * 100) + "%"));
        r.add(slider("Vertical (custom)", 0.04f, 0.98f, 0.01f, () -> L.y, v -> { L.y = v; L.place = com.tuneflow.core.lyrics.LyricsConfig.Place.CUSTOM; }, v -> Math.round(v * 100) + "%"));
        r.add(slider("Distance from bottom", 40, 200, 2, () -> (float) L.bottomMargin, v -> { L.bottomMargin = Math.round(v); L.place = com.tuneflow.core.lyrics.LyricsConfig.Place.BOTTOM; }, v -> Math.round(v) + " px"));
        r.add(slider("Text width", 0.25f, 0.95f, 0.01f, () -> L.width, v -> L.width = v, v -> Math.round(v * 100) + "%"));
        r.add(choice("Alignment", com.tuneflow.core.lyrics.LyricsConfig.Align.values(), () -> L.align, v -> L.align = v));
        r.add(header("Size"));
        r.add(slider("Overall size", 0.6f, 3f, 0.05f, () -> L.size, v -> L.size = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Current line", 0.6f, 2f, 0.05f, () -> L.currentSize, v -> L.currentSize = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Previous lines", 0.4f, 1.6f, 0.05f, () -> L.prevSize, v -> L.prevSize = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Next lines", 0.4f, 1.6f, 0.05f, () -> L.nextSize, v -> L.nextSize = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Line spacing", 0.6f, 2f, 0.05f, () -> L.lineSpacing, v -> L.lineSpacing = v, v -> String.format("%.2fx", v)));
        r.add(new ButtonsRow(new String[] { "Reset position", "Reset size" }, new Runnable[] { () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.POSITION), () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.SIZE) }));
        r.add(header("Lines"));
        r.add(slider("Previous lines", 0, 3, 1, () -> (float) L.prevLines, v -> L.prevLines = Math.round(v), v -> Integer.toString(Math.round(v))));
        r.add(slider("Next lines", 0, 3, 1, () -> (float) L.nextLines, v -> L.nextLines = Math.round(v), v -> Integer.toString(Math.round(v))));
        r.add(slider("Fade of previous", 0f, 1f, 0.05f, () -> L.prevFade, v -> L.prevFade = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Fade of next", 0f, 1f, 0.05f, () -> L.nextFade, v -> L.nextFade = v, v -> Math.round(v * 100) + "%"));
        r.add(header("Colours"));
        r.add(color("Current line", () -> L.currentColor, v -> L.currentColor = v));
        r.add(color("Previous lines", () -> L.prevColor, v -> L.prevColor = v));
        r.add(color("Next lines", () -> L.nextColor, v -> L.nextColor = v));
        r.add(color("Highlight effect", () -> L.highlightColor, v -> L.highlightColor = v));
        r.add(color("Background", () -> L.bgColor, v -> L.bgColor = v));
        r.add(color("Border", () -> L.borderColor, v -> L.borderColor = v));
        r.add(color("Shadow", () -> L.shadowColor, v -> L.shadowColor = v));
        r.add(slider("Overall opacity", 0.1f, 1f, 0.05f, () -> L.opacity, v -> L.opacity = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Current opacity", 0.1f, 1f, 0.05f, () -> L.currentOpacity, v -> L.currentOpacity = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Previous opacity", 0f, 1f, 0.05f, () -> L.prevOpacity, v -> L.prevOpacity = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Next opacity", 0f, 1f, 0.05f, () -> L.nextOpacity, v -> L.nextOpacity = v, v -> Math.round(v * 100) + "%"));
        r.add(button("Reset colours", () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.COLORS)));
        r.add(header("Background"));
        r.add(toggle("Enable background", () -> L.bgEnabled, v -> L.bgEnabled = v));
        r.add(slider("Opacity", 0f, 1f, 0.05f, () -> L.bgOpacity, v -> L.bgOpacity = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Padding", 0, 24, 1, () -> (float) L.bgPadding, v -> L.bgPadding = Math.round(v), v -> Math.round(v) + " px"));
        r.add(choice("Corner style", com.tuneflow.core.lyrics.LyricsConfig.Corner.values(), () -> L.bgCorner, v -> L.bgCorner = v));
        r.add(slider("Width (0 = fit text)", 0f, 1f, 0.05f, () -> L.bgWidth, v -> L.bgWidth = v < 0.25f ? 0f : v, v -> v < 0.25f ? "fit" : Math.round(v * 100) + "%"));
        r.add(slider("Extra height", 0, 40, 1, () -> (float) L.bgHeightExtra, v -> L.bgHeightExtra = Math.round(v), v -> Math.round(v) + " px"));
        r.add(toggle("Border", () -> L.border, v -> L.border = v));
        r.add(button("Reset background", () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.BACKGROUND)));
        r.add(header("Text"));
        r.add(toggle("Bold current line", () -> L.boldCurrent, v -> L.boldCurrent = v));
        r.add(toggle("Text shadow", () -> L.shadow, v -> L.shadow = v));
        r.add(toggle("Text outline", () -> L.outline, v -> L.outline = v));
        r.add(header("Animation"));
        r.add(toggle("Animation", () -> L.animEnabled, v -> L.animEnabled = v));
        r.add(choice("Style", com.tuneflow.core.lyrics.LyricsConfig.Anim.values(), () -> L.anim, v -> L.anim = v));
        r.add(slider("Speed", 0.3f, 3f, 0.1f, () -> L.animSpeed, v -> L.animSpeed = v, v -> String.format("%.1fx", v)));
        r.add(slider("Motion strength", 0f, 1.5f, 0.1f, () -> L.animStrength, v -> L.animStrength = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Highlight strength", 0f, 1.5f, 0.1f, () -> L.highlight, v -> L.highlight = v, v -> Math.round(v * 100) + "%"));
        r.add(slider("Fade in", 0, 1500, 50, () -> (float) L.fadeInMs, v -> L.fadeInMs = Math.round(v), v -> Math.round(v) + " ms"));
        r.add(slider("Fade out", 0, 1500, 50, () -> (float) L.fadeOutMs, v -> L.fadeOutMs = Math.round(v), v -> Math.round(v) + " ms"));
        r.add(button("Reset animation", () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.ANIMATION)));
        r.add(header("Source"));
        r.add(info("Provider", () -> "LRCLIB (online, free, no key)"));
        r.add(info("Timing", () -> "per line (no word timing available)"));
        r.add(info("Status", () -> { var ls = LyricsService.state(); return Ui.fit(ls.status().name().toLowerCase() + (ls.reason() == null || ls.reason().isEmpty() ? "" : " (" + ls.reason() + ")"), 175); }));
        r.add(info("Matched", () -> { var ls = LyricsService.state(); return ls.matched() == null || ls.matched().isEmpty() ? "-" : Ui.fit(ls.matched(), 175); }));
        r.add(toggle("Cache lyrics on disk", () -> L.cacheOnDisk, v -> L.cacheOnDisk = v));
        r.add(header("Reset"));
        r.add(button("Reset ALL lyrics settings", () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.ALL)));
        r.add(info("Note", () -> "only touches Lyrics, nothing else"));
    }

    // ---------------------------------------------------------------- 0.8.2 Lyrics sections
    private enum LSec {
        GENERAL("General"), FLYING("Flying"), WORLD("3D Space"), MOTION("Motion"), FONTS("Fonts"), COLORS("Colors"),
        BACKDROP("Backdrop"), LINES("Lines"), SYNC("Sync"), HUD2D("2D HUD"), ADVANCED("Advanced");
        final String label; LSec(String l) { label = l; }
    }
    private LSec lsec = LSec.GENERAL;
    private final LyricsPreview3D preview3d = new LyricsPreview3D();

    private void lyricsRows(List<Row> r) {
        r.add(new SectionRow());
        switch (lsec) {
            case GENERAL -> generalRows(r);
            case FLYING -> flyRows(r);
            case WORLD -> worldRows(r);
            case MOTION -> motionRows(r);
            case FONTS -> fontRows(r);
            case COLORS -> colorRows(r);
            case BACKDROP -> backdropRows(r);
            case LINES -> lineRows(r);
            case SYNC -> syncRows(r);
            case HUD2D -> hud2dRows(r);
            case ADVANCED -> advancedRows(r);
        }
    }

    private static String pct(float v) { return Math.round(v * 100) + "%"; }
    private static String deg(float v) { return Math.round(v) + "\u00B0"; }
    private static String blk(float v) { return String.format("%.2f", v); }
    private void resetBtn(List<Row> r, String label, com.tuneflow.core.lyrics.LyricsConfig.Group g) { r.add(button(label, () -> { resetLyrics(g); rows = buildRows(tab); })); }

    private void generalRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Lyrics"));
        r.add(toggle("Enable lyrics", () -> L.enabled, v -> L.enabled = v));
        r.add(choice("Rendering", com.tuneflow.core.lyrics.LyricsConfig.Render.values(), () -> L.render, v -> L.render = v));
        r.add(info("3D renderer", () -> com.tuneflow.client.render3d.LyricsWorld3D.failed ? "OFF (error) - 2D fallback" : (L.render == com.tuneflow.core.lyrics.LyricsConfig.Render.HUD_2D ? "2D HUD selected" : "world space")));
        r.add(toggle("Auto show when music starts", () -> L.autoShow, v -> L.autoShow = v));
        r.add(toggle("Hide when no track", () -> L.hideWhenNoTrack, v -> L.hideWhenNoTrack = v));
        r.add(toggle("Show while paused", () -> L.showWhenPaused, v -> L.showWhenPaused = v));
        r.add(toggle("Hide with F1 (hide HUD)", () -> L.hideWithHud, v -> L.hideWithHud = v));
        r.add(toggle("Visible through walls", () -> L.throughWalls, v -> L.throughWalls = v));
        r.add(toggle("Show unsynced lyrics (2D, labelled)", () -> L.allowPlain, v -> L.allowPlain = v));
        r.add(button("Show / hide now (manual)", () -> TuneFlowRuntime.toggleLyricsManual()));
        r.add(header("Placement"));
        r.add(choice("World preset", com.tuneflow.core.lyrics.LyricsConfig.Preset.values(), () -> L.preset, v -> { L.applyPreset(v); }));
        r.add(choice("Follow", com.tuneflow.core.lyrics.LyricsConfig.Follow.values(), () -> L.follow, v -> { L.follow = v; com.tuneflow.client.render3d.LyricsWorld3D.reanchor(); preview3d.reanchor(); }));
        r.add(button("Re-anchor here (world fixed)", () -> { com.tuneflow.client.render3d.LyricsWorld3D.reanchor(); preview3d.reanchor(); }));
        r.add(info("Tip", () -> "Follow = floats in front of you; World fixed stays where placed"));
        resetBtn(r, "Reset ALL lyrics settings", com.tuneflow.core.lyrics.LyricsConfig.Group.ALL);
    }

    private void flyRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Flying lyrics (each line is its own world object)"));
        r.add(choice("Rendering", com.tuneflow.core.lyrics.LyricsConfig.Render.values(), () -> L.render, v -> L.render = v));
        r.add(choice("Animation style", com.tuneflow.core.lyrics.LyricsConfig.FlyPreset.values(), () -> L.flyPreset, v -> L.flyPreset = v));
        r.add(slider("Text size", 0.6f, 6f, 0.1f, () -> L.flyScale, v -> L.flyScale = v, v -> pct(v / 2.2f)));
        r.add(slider("Floating speed", 0f, 4f, 0.1f, () -> L.flySpeed, v -> L.flySpeed = v, v -> String.format("%.1fx", v)));
        r.add(slider("Movement intensity", 0f, 2f, 0.05f, () -> L.flyIntensity, v -> L.flyIntensity = v, v -> pct(v)));
        r.add(slider("Spawn distance", 3f, 30f, 0.5f, () -> L.spawnDistance, v -> L.spawnDistance = v, v -> blk(v) + " blocks"));
        r.add(slider("Spawn height", -3f, 5f, 0.1f, () -> L.spawnHeight, v -> L.spawnHeight = v, v -> blk(v)));
        r.add(slider("Spawn spread", 0f, 6f, 0.1f, () -> L.spawnSpread, v -> L.spawnSpread = v, v -> blk(v)));
        r.add(slider("Maximum active lines", 1f, 12f, 1f, () -> (float) L.maxActive, v -> L.maxActive = Math.round(v), v -> Math.round(v) + ""));
        r.add(slider("Line lifetime", 3f, 20f, 0.5f, () -> L.flyLife, v -> L.flyLife = v, v -> blk(v) + " s"));
        r.add(toggle("Lines follow the view (off = stay in the world)", () -> L.flyFollowView, v -> L.flyFollowView = v));
        r.add(choice("Arabic alignment", com.tuneflow.core.lyrics.LyricsConfig.Align.values(), () -> L.alignArabic, v -> L.alignArabic = v));
        r.add(choice("English alignment", com.tuneflow.core.lyrics.LyricsConfig.Align.values(), () -> L.alignEnglish, v -> L.alignEnglish = v));
        r.add(choice("Performance quality", com.tuneflow.core.lyrics.LyricsConfig.Quality.values(), () -> L.quality, v -> L.quality = v));
        r.add(info("Unit", () -> "a line = one lyric line (no per-word timing exists)"));
        resetBtn(r, "Reset flying settings", com.tuneflow.core.lyrics.LyricsConfig.Group.FLY);
    }

    private void worldRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("World position"));
        r.add(slider("Distance from camera", 1.2f, 14f, 0.1f, () -> L.distance, v -> L.distance = v, v -> blk(v) + " blocks"));
        r.add(slider("Horizontal offset", -4f, 4f, 0.05f, () -> L.hOffset, v -> { L.hOffset = v; L.preset = com.tuneflow.core.lyrics.LyricsConfig.Preset.CUSTOM; }, v -> blk(v)));
        r.add(slider("Vertical offset", -3f, 3f, 0.05f, () -> L.vOffset, v -> { L.vOffset = v; L.preset = com.tuneflow.core.lyrics.LyricsConfig.Preset.CUSTOM; }, v -> blk(v)));
        r.add(slider("Depth offset", -3f, 6f, 0.1f, () -> L.depthOffset, v -> L.depthOffset = v, v -> blk(v)));
        r.add(slider("X position (world fixed)", -8f, 8f, 0.1f, () -> L.worldX, v -> L.worldX = v, v -> blk(v)));
        r.add(slider("Y position (world fixed)", -8f, 8f, 0.1f, () -> L.worldY, v -> L.worldY = v, v -> blk(v)));
        r.add(slider("Z position (world fixed)", -8f, 8f, 0.1f, () -> L.worldZ, v -> L.worldZ = v, v -> blk(v)));
        r.add(slider("Camera follow softness", 0f, 1f, 0.05f, () -> L.followLag, v -> L.followLag = v, v -> v < 0.01f ? "rigid" : pct(v)));
        r.add(slider("Near limit", 0.3f, 6f, 0.1f, () -> L.nearLimit, v -> L.nearLimit = v, v -> blk(v)));
        r.add(slider("Far limit", 8f, 96f, 1f, () -> L.farLimit, v -> L.farLimit = v, v -> Math.round(v) + " blocks"));
        resetBtn(r, "Reset position", com.tuneflow.core.lyrics.LyricsConfig.Group.WORLD);
        r.add(header("3D rotation"));
        r.add(choice("Billboard mode", com.tuneflow.core.lyrics.LyricsConfig.Billboard.values(), () -> L.billboard, v -> L.billboard = v));
        r.add(slider("X rotation (tilt)", -90f, 90f, 1f, () -> L.rotX, v -> L.rotX = v, v -> deg(v)));
        r.add(slider("Y rotation (turn)", -90f, 90f, 1f, () -> L.rotY, v -> L.rotY = v, v -> deg(v)));
        r.add(slider("Z rotation (roll)", -45f, 45f, 1f, () -> L.rotZ, v -> L.rotZ = v, v -> deg(v)));
        r.add(slider("Fixed world yaw", -180f, 180f, 1f, () -> L.fixedYaw, v -> L.fixedYaw = v, v -> deg(v)));
        r.add(slider("Rotation speed", 0f, 90f, 1f, () -> L.rotSpeed, v -> L.rotSpeed = v, v -> Math.round(v) + " deg/s"));
        r.add(choice("Rotation direction", com.tuneflow.core.lyrics.LyricsConfig.Spin.values(), () -> L.rotDir, v -> L.rotDir = v));
        resetBtn(r, "Reset rotation", com.tuneflow.core.lyrics.LyricsConfig.Group.ROTATION);
        r.add(header("3D scale"));
        r.add(slider("Overall 3D scale", 0.3f, 4f, 0.05f, () -> L.scale3d, v -> L.scale3d = v, v -> pct(v)));
        r.add(slider("Current line scale", 0.6f, 2f, 0.05f, () -> L.currentSize, v -> L.currentSize = v, v -> pct(v)));
        r.add(slider("Previous line scale", 0.4f, 1.6f, 0.05f, () -> L.prevSize, v -> L.prevSize = v, v -> pct(v)));
        r.add(slider("Next line scale", 0.4f, 1.6f, 0.05f, () -> L.nextSize, v -> L.nextSize = v, v -> pct(v)));
        r.add(slider("Depth scale (far lines shrink)", 0f, 1f, 0.05f, () -> L.depthScale, v -> L.depthScale = v, v -> pct(v)));
        r.add(slider("Distance scaling", 0f, 1f, 0.05f, () -> L.distanceScaling, v -> L.distanceScaling = v, v -> v < 0.01f ? "world size" : (v > 0.99f ? "constant on screen" : pct(v))));
        r.add(header("Depth"));
        r.add(slider("Text depth (thickness)", 0f, 1f, 0.05f, () -> L.textDepth, v -> L.textDepth = v, v -> pct(v)));
        r.add(slider("Depth separation (lines)", 0f, 2f, 0.05f, () -> L.depthSeparation, v -> L.depthSeparation = v, v -> blk(v)));
        r.add(slider("Perspective strength", 0.3f, 2f, 0.05f, () -> L.perspective, v -> L.perspective = v, v -> pct(v)));
        r.add(slider("Depth movement", 0f, 2f, 0.05f, () -> L.depthMove, v -> L.depthMove = v, v -> pct(v)));
        r.add(slider("Max thickness layers", 0f, 6f, 1f, () -> (float) L.maxLayers, v -> L.maxLayers = Math.round(v), v -> Math.round(v) + ""));
        resetBtn(r, "Reset depth and scale", com.tuneflow.core.lyrics.LyricsConfig.Group.DEPTH);
    }

    private void motionRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Floating animation"));
        r.add(toggle("Enable animation", () -> L.animEnabled, v -> L.animEnabled = v));
        r.add(choice("Style", com.tuneflow.core.lyrics.LyricsConfig.Motion.values(), () -> L.motion, v -> L.motion = v));
        r.add(choice("Direction", com.tuneflow.core.lyrics.LyricsConfig.Dir.values(), () -> L.motionDir, v -> L.motionDir = v));
        r.add(slider("Animation speed", 0f, 3f, 0.1f, () -> L.animSpeed, v -> L.animSpeed = v, v -> String.format("%.1fx", v)));
        r.add(slider("Floating speed", 0f, 4f, 0.1f, () -> L.floatSpeed, v -> L.floatSpeed = v, v -> String.format("%.1fx", v)));
        r.add(slider("Floating height", 0f, 0.4f, 0.01f, () -> L.floatHeight, v -> L.floatHeight = v, v -> blk(v)));
        r.add(slider("Rotation angle (sway)", 0f, 30f, 1f, () -> L.swayAngle, v -> L.swayAngle = v, v -> deg(v)));
        r.add(slider("Movement intensity", 0f, 2f, 0.05f, () -> L.intensity, v -> L.intensity = v, v -> pct(v)));
        r.add(slider("Smoothness", 0f, 1f, 0.05f, () -> L.smoothness, v -> L.smoothness = v, v -> pct(v)));
        r.add(slider("Transition duration", 0f, 2000f, 50f, () -> (float) L.transitionMs, v -> L.transitionMs = Math.round(v), v -> Math.round(v) + " ms"));
        r.add(toggle("Freeze motion while paused", () -> L.freezeOnPause, v -> L.freezeOnPause = v));
        r.add(header("Custom style mix (used by Style = Custom)"));
        r.add(slider("Float", 0f, 1f, 0.05f, () -> L.cFloat, v -> L.cFloat = v, v -> pct(v)));
        r.add(slider("Sway", 0f, 1f, 0.05f, () -> L.cSway, v -> L.cSway = v, v -> pct(v)));
        r.add(slider("Depth drift", 0f, 1f, 0.05f, () -> L.cDepth, v -> L.cDepth = v, v -> pct(v)));
        r.add(slider("Beat pulse", 0f, 1f, 0.05f, () -> L.cPulse, v -> L.cPulse = v, v -> pct(v)));
        r.add(info("2D HUD fades", () -> "Fade in/out sliders live in '2D HUD'"));
        resetBtn(r, "Reset motion", com.tuneflow.core.lyrics.LyricsConfig.Group.MOTION);
    }

    private void fontRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Current line"));
        r.add(choice("Font", com.tuneflow.core.lyrics.LyricsConfig.FontFamily.values(), () -> L.fontCurrent, v -> L.fontCurrent = v));
        r.add(toggle("Bold", () -> L.boldCurrent, v -> L.boldCurrent = v));
        r.add(toggle("Italic", () -> L.italicCurrent, v -> L.italicCurrent = v));
        r.add(header("Other lines"));
        r.add(choice("Font", com.tuneflow.core.lyrics.LyricsConfig.FontFamily.values(), () -> L.fontSecondary, v -> L.fontSecondary = v));
        r.add(toggle("Bold", () -> L.boldSecondary, v -> L.boldSecondary = v));
        r.add(toggle("Italic", () -> L.italicSecondary, v -> L.italicSecondary = v));
        r.add(header("Size and spacing"));
        r.add(slider("Font scale", 0.5f, 2f, 0.05f, () -> L.fontScale, v -> L.fontScale = v, v -> pct(v)));
        r.add(slider("Letter spacing", 0f, 4f, 0.25f, () -> L.letterSpacing, v -> L.letterSpacing = v, v -> v < 0.01f ? "normal" : blk(v) + " px"));
        r.add(slider("Word spacing", 0f, 10f, 0.5f, () -> L.wordSpacing, v -> L.wordSpacing = v, v -> v < 0.01f ? "normal" : blk(v) + " px"));
        r.add(slider("Line spacing", 0.6f, 2f, 0.05f, () -> L.lineSpacing, v -> L.lineSpacing = v, v -> String.format("%.2fx", v)));
        r.add(slider("Max line width", 120f, 700f, 10f, () -> L.maxLinePx, v -> L.maxLinePx = v, v -> Math.round(v) + " px"));
        r.add(header("Outline and shadow"));
        r.add(toggle("Text outline", () -> L.outline, v -> L.outline = v));
        r.add(toggle("Soft outline", () -> L.softOutline, v -> L.softOutline = v));
        r.add(toggle("Text shadow", () -> L.shadow, v -> L.shadow = v));
        r.add(toggle("3D shadow (thickness)", () -> L.shadow3d, v -> L.shadow3d = v));
        r.add(header("About fonts"));
        r.add(info("Bundled", () -> "Sans (Roboto), Rounded (Fredoka), Hand (Amatic)"));
        r.add(info("Vanilla", () -> "Default, Uniform, Alt (runic), Illager"));
        r.add(info("Custom font", () -> L.fontCustom.isEmpty() ? "/tuneflow lyrics font <ns:name>" : Ui.fit(L.fontCustom, 150)));
        r.add(info("Weight", () -> "Regular / Bold only (Minecraft limit)"));
        r.add(info("Smoothing", () -> "fixed by Minecraft (TTF oversample x4)"));
        r.add(info("Arabic", () -> "shaped + RTL here; glyphs come from the font"));
        resetBtn(r, "Reset fonts", com.tuneflow.core.lyrics.LyricsConfig.Group.FONT);
    }

    private void colorRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Colours"));
        r.add(color("Current line", () -> L.currentColor, v -> L.currentColor = v));
        r.add(color("Previous lines", () -> L.prevColor, v -> L.prevColor = v));
        r.add(color("Next lines", () -> L.nextColor, v -> L.nextColor = v));
        r.add(color("Highlight", () -> L.highlightColor, v -> L.highlightColor = v));
        r.add(color("Outline", () -> L.outlineColor, v -> L.outlineColor = v));
        r.add(color("Shadow", () -> L.shadowColor, v -> L.shadowColor = v));
        r.add(color("Gradient end", () -> L.gradientColor, v -> L.gradientColor = v));
        r.add(color("Background", () -> L.bgColor, v -> L.bgColor = v));
        r.add(header("Opacity"));
        r.add(slider("Overall", 0.1f, 1f, 0.05f, () -> L.opacity, v -> L.opacity = v, v -> pct(v)));
        r.add(slider("Text", 0.1f, 1f, 0.05f, () -> L.textOpacity, v -> L.textOpacity = v, v -> pct(v)));
        r.add(slider("Current line", 0.1f, 1f, 0.05f, () -> L.currentOpacity, v -> L.currentOpacity = v, v -> pct(v)));
        r.add(slider("Previous lines", 0f, 1f, 0.05f, () -> L.prevOpacity, v -> L.prevOpacity = v, v -> pct(v)));
        r.add(slider("Next lines", 0f, 1f, 0.05f, () -> L.nextOpacity, v -> L.nextOpacity = v, v -> pct(v)));
        r.add(slider("Outline", 0f, 1f, 0.05f, () -> L.outlineOpacity, v -> L.outlineOpacity = v, v -> pct(v)));
        r.add(slider("Shadow", 0f, 1f, 0.05f, () -> L.shadowOpacity, v -> L.shadowOpacity = v, v -> pct(v)));
        r.add(header("Effects (all cheap: a few extra text passes, nothing per pixel)"));
        r.add(toggle("Karaoke highlight (wipe)", () -> L.karaokeHighlight, v -> L.karaokeHighlight = v));
        r.add(toggle("Gradient text", () -> L.gradientText, v -> L.gradientText = v));
        r.add(toggle("Glow", () -> L.glow, v -> L.glow = v));
        r.add(toggle("Neon style", () -> L.neon, v -> L.neon = v));
        r.add(toggle("Cinematic highlight", () -> L.cinematicHighlight, v -> L.cinematicHighlight = v));
        resetBtn(r, "Reset colours and effects", com.tuneflow.core.lyrics.LyricsConfig.Group.EFFECTS);
        r.add(button("Reset base colours", () -> { resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.COLORS); rows = buildRows(tab); }));
    }

    private void backdropRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Backdrop behind the current line"));
        r.add(toggle("Enable background", () -> L.bgEnabled, v -> L.bgEnabled = v));
        r.add(choice("Style", com.tuneflow.core.lyrics.LyricsConfig.BgStyle.values(), () -> L.bgStyle, v -> L.bgStyle = v));
        r.add(color("Colour", () -> L.bgColor, v -> L.bgColor = v));
        r.add(slider("Opacity", 0f, 1f, 0.05f, () -> L.bgOpacity, v -> L.bgOpacity = v, v -> pct(v)));
        r.add(slider("Scale", 0.6f, 2f, 0.05f, () -> L.bgScale, v -> L.bgScale = v, v -> pct(v)));
        r.add(slider("Padding", 0f, 24f, 1f, () -> (float) L.bgPadding, v -> L.bgPadding = Math.round(v), v -> Math.round(v) + " px"));
        r.add(slider("Depth (slab thickness)", 0f, 0.3f, 0.01f, () -> L.bgDepth, v -> L.bgDepth = v, v -> blk(v)));
        r.add(slider("Rotation", -30f, 30f, 1f, () -> L.bgRotation, v -> L.bgRotation = v, v -> deg(v)));
        r.add(toggle("Animate (breathe + sway)", () -> L.bgAnimate, v -> L.bgAnimate = v));
        r.add(info("Note", () -> "Transparent / Soft / Slab (real box) / Cinematic bars"));
        resetBtn(r, "Reset backdrop", com.tuneflow.core.lyrics.LyricsConfig.Group.BACKDROP3D);
    }

    private void lineRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Layout around the current line"));
        r.add(choice("Layout", com.tuneflow.core.lyrics.LyricsConfig.Layout.values(), () -> L.layout, v -> L.layout = v));
        r.add(choice("Next lines appear", com.tuneflow.core.lyrics.LyricsConfig.Dir.values(), () -> L.order, v -> L.order = v));
        r.add(slider("Previous lines", 0, 3, 1, () -> (float) L.prevLines, v -> L.prevLines = Math.round(v), v -> Math.round(v) + ""));
        r.add(slider("Next lines", 0, 3, 1, () -> (float) L.nextLines, v -> L.nextLines = Math.round(v), v -> Math.round(v) + ""));
        r.add(slider("Line spacing", 0.6f, 2f, 0.05f, () -> L.lineSpacing, v -> L.lineSpacing = v, v -> String.format("%.2fx", v)));
        r.add(slider("Fade of previous", 0f, 1f, 0.05f, () -> L.prevFade, v -> L.prevFade = v, v -> pct(v)));
        r.add(slider("Fade of next", 0f, 1f, 0.05f, () -> L.nextFade, v -> L.nextFade = v, v -> pct(v)));
        r.add(slider("Previous opacity", 0f, 1f, 0.05f, () -> L.prevOpacity, v -> L.prevOpacity = v, v -> pct(v)));
        r.add(slider("Next opacity", 0f, 1f, 0.05f, () -> L.nextOpacity, v -> L.nextOpacity = v, v -> pct(v)));
        r.add(header("Custom layout (Layout = Custom)"));
        r.add(slider("Step right", -2f, 2f, 0.05f, () -> L.customDx, v -> L.customDx = v, v -> blk(v)));
        r.add(slider("Step down", -2f, 2f, 0.05f, () -> L.customDy, v -> L.customDy = v, v -> blk(v)));
        r.add(slider("Step deeper", -2f, 2f, 0.05f, () -> L.customDz, v -> L.customDz = v, v -> blk(v)));
        r.add(slider("Turn per line", -60f, 60f, 1f, () -> L.customYaw, v -> L.customYaw = v, v -> deg(v)));
        resetBtn(r, "Reset layout", com.tuneflow.core.lyrics.LyricsConfig.Group.LAYOUT);
    }

    private void advancedRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Preview"));
        r.add(toggle("Preview camera sway (shows depth)", () -> L.previewOrbit, v -> L.previewOrbit = v));
        r.add(header("Renderer status"));
        r.add(info("Lines drawn", () -> com.tuneflow.client.render3d.LyricsWorld3D.lastItems + " (" + com.tuneflow.client.render3d.LyricsWorld3D.lastSubmits + " submits)"));
        r.add(info("Last error", () -> { String e = com.tuneflow.client.render3d.LyricsWorld3D.lastError; return e.isEmpty() ? "none" : Ui.fit(e, 160); }));
        r.add(button("Re-enable 3D renderer", () -> { com.tuneflow.client.render3d.LyricsWorld3D.failed = false; com.tuneflow.client.render3d.LyricsWorld3D.reset(); }));
        r.add(header("Source"));
        r.add(info("Provider", () -> "LRCLIB (online, free, no key)"));
        r.add(info("Timing", () -> "per line (no word timing available)"));
        r.add(info("Status", () -> { var ls = LyricsService.state(); return Ui.fit(ls.status().name().toLowerCase() + (ls.reason() == null || ls.reason().isEmpty() ? "" : " (" + ls.reason() + ")"), 175); }));
        r.add(toggle("Cache lyrics on disk", () -> L.cacheOnDisk, v -> L.cacheOnDisk = v));
        r.add(header("Reset"));
        resetBtn(r, "Reset ALL lyrics settings", com.tuneflow.core.lyrics.LyricsConfig.Group.ALL);
    }

    /** Chip bar to jump between the Lyrics sections (two rows, touch-sized). */
    private final class SectionRow extends Row {
        SectionRow() { h = 38; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            LSec[] v = LSec.values();
            int per = (v.length + 1) / 2, bw = (w - (per - 1) * 3) / per;
            for (int i = 0; i < v.length; i++) {
                int bx = x + (i % per) * (bw + 3), by = y + (i / per) * 19;
                boolean on = v[i] == lsec;
                Ui.roundRect(c, bx, by, bw, 17, 3, Argb.mulAlpha(on ? acc : 0xFF2A3644, (on ? 0.55f : 0.45f) * a));
                Ui.textCentered(c, Ui.fit(v[i].label, bw - 4), bx + bw / 2, by + 4, Argb.mulAlpha(on ? 0xFFFFFFFF : 0xFFB8C6D3, a), false);
            }
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            LSec[] v = LSec.values();
            int per = (v.length + 1) / 2, bw = (w - (per - 1) * 3) / per;
            int col = Math.min(per - 1, Math.max(0, (int) ((lx - x) / (bw + 3)))), row = ly - y >= 19 ? 1 : 0;
            int i = row * per + col;
            if (i < v.length && v[i] != lsec) { lsec = v[i]; rows = buildRows(tab); scroll = 0; scrollTarget = 0; }
            return true;
        }
    }

    private void syncRows(List<Row> r) {
        var L = TuneFlowRuntime.lyrics;
        r.add(header("Lyrics sync offset"));
        r.add(slider("Offset", -5000, 5000, 10, () -> (float) L.syncMs, v -> L.syncMs = Math.round(v), v -> (v > 0 ? "+" : "") + Math.round(v) + " ms"));
        r.add(new ButtonsRow(new String[] { "-100", "-10", "+10", "+100" },
            new Runnable[] { () -> L.syncMs -= 100, () -> L.syncMs -= 10, () -> L.syncMs += 10, () -> L.syncMs += 100 }));
        r.add(button("Reset offset to 0", () -> resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group.SYNC)));
        r.add(info("Meaning", () -> "+ = lyrics earlier, - = later"));
        r.add(choice("Sync mode", com.tuneflow.core.lyrics.LyricsConfig.SyncMode.values(), () -> L.syncMode, v -> L.syncMode = v));
        r.add(slider("Anticipate by", 0f, 600f, 10f, () -> (float) L.leadMs, v -> L.leadMs = Math.round(v), v -> Math.round(v) + " ms"));
        r.add(info("Anticipate", () -> "lines start early so motion lands on the beat"));
        r.add(info("Does not affect", () -> "the Spotify connection"));
        r.add(header("Playback clock"));
        r.add(info("Timing source", () -> "Android MediaSession position (companion), re-based on every update"));
        r.add(info("Position", () -> { long p = TuneFlowRuntime.positionMs(); return (p / 60000) + ":" + String.format("%02d", (p / 1000) % 60) + "." + String.format("%03d", p % 1000); }));
        r.add(info("State", () -> TuneFlowRuntime.LINK.play().name().toLowerCase()));
        r.add(info("Re-calibrated by", () -> "every companion update (seek, pause, track)"));
    }

    private void resetLyrics(com.tuneflow.core.lyrics.LyricsConfig.Group g) {
        TuneFlowRuntime.lyrics.reset(g);
        TuneFlowRuntime.markLyricsDirty();
    }

    private static final int[] PALETTE = { 0xFFFFFFFF, 0xFFFFC2DC, 0xFFFF5A7A, 0xFFFFA24A, 0xFFFFE066, 0xFF71E6A1, 0xFF4FD8E8, 0xFF6FA8FF, 0xFFB48CFF, 0xFFB4B8C4, 0xFF000000 };

    private final class HeaderRow extends Row {
        final String text;
        HeaderRow(String t) { text = t; h = 15; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            Ui.text(c, text.toUpperCase(), x + 4, y + 4, Argb.mulAlpha(acc, a), true);
            c.fill(x + 4, y + 13, x + w - 4, y + 14, Argb.mulAlpha(acc, 0.35f * a));
        }
    }

    private final class ColorRow extends Row {
        final String label; final java.util.function.IntSupplier get; final java.util.function.IntConsumer set;
        ColorRow(String l, java.util.function.IntSupplier g, java.util.function.IntConsumer s2) { label = l; get = g; set = s2; }
        int sx(int x, int w, int i) { return x + w - 8 - (PALETTE.length - i) * 13; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, label, x, y, a);
            int cur = get.getAsInt() | 0xFF000000;
            boolean found = false;
            for (int i = 0; i < PALETTE.length; i++) {
                int px = sx(x, w, i);
                if (PALETTE[i] == cur) { found = true; Ui.roundRect(c, px - 1, y + 3, 13, 13, 3, Argb.mulAlpha(0xFFFFFFFF, a)); }
                Ui.roundRect(c, px, y + 4, 11, 11, 2, Argb.mulAlpha(PALETTE[i], a));
            }
            if (!found) Ui.roundRect(c, sx(x, w, 0) - 16, y + 4, 11, 11, 2, Argb.mulAlpha(cur, a));
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            for (int i = 0; i < PALETTE.length; i++) {
                int px = sx(x, w, i);
                if (lx >= px - 1 && lx < px + 12) { set.accept(PALETTE[i]); return true; }
            }
            return false;
        }
    }

    private void rgb(List<Row> r, java.util.function.IntSupplier get, java.util.function.IntConsumer set) {
        String[] n = { "Red", "Green", "Blue" };
        for (int ch = 0; ch < 3; ch++) {
            final int shift = 16 - 8 * ch;
            r.add(slider(n[ch], 0, 255, 1, () -> (float) ((get.getAsInt() >> shift) & 255), v -> {
                int cur = get.getAsInt() & 0xFFFFFF;
                int val = Math.max(0, Math.min(255, Math.round(v)));
                set.accept(0xFF000000 | (cur & ~(0xFF << shift)) | (val << shift));
            }, v -> Integer.toString(Math.round(v))));
        }
    }

    /** Cycles the kill effect: random + the eight effects. */
    private final class FxChoiceRow extends Row {
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, "Effect", x, y, a);
            int arrow = Argb.mulAlpha(Argb.lerp(0xFF6B7B8C, acc, hover), a);
            Ui.text(c, "<", x + w - 134, y + 6, arrow, false);
            Ui.text(c, ">", x + w - 12, y + 6, arrow, false);
            String name = KillEffect.isRandom(s.killFxId) ? "Random" : KillEffect.byId(s.killFxId).label;
            Ui.textCentered(c, Ui.fit(name, 100), x + w - 70, y + 6, Argb.mulAlpha(0xFFFFFFFF, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            if (lx < x + w - 136) return false;
            s.killFxId = KillEffect.cycle(s.killFxId, lx < x + w - 70 ? -1 : 1);
            fxClock = 0;
            return true;
        }
    }

    private double fxClock;

    /** Loops the selected effect on a mannequin so colour / strength / speed changes are visible at once. */
    private final class KillPreviewRow extends Row {
        private final Preview3D view = new Preview3D();
        KillPreviewRow() { h = 130; }
        @Override boolean draggable() { return true; }
        @Override boolean click(double lx, double ly, int x, int y, int w) { view.dragging = true; return true; }
        @Override void dragBy(double dx, double dy) { view.dragBy(dx, dy); }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            if (dragging != this) view.dragging = false;
            view.tick(dt);
            fxClock += dt;
            KillEffect e;
            double age;
            if (KillEffect.isRandom(s.killFxId)) {
                double per = 3.0;
                int idx = (int) (fxClock / per);
                e = KillEffect.values()[Math.floorMod(idx, KillEffect.values().length)];
                age = (fxClock % per) * s.killFxSpeed;
            } else {
                e = KillEffect.byId(s.killFxId);
                double dur = e.seconds / s.killFxSpeed;
                age = Math.min(e.seconds, (fxClock % (dur + 0.9)) * s.killFxSpeed);
            }
            c.fill(x, y, x + w, y + h, Argb.of(Math.round(90 * a), 6, 9, 14));
            view.drawKill(c, x, y, w, h, e, age, s, a);
            Ui.text(c, "3D  -  drag to rotate", x + 6, y + h - 12, Argb.mulAlpha(0xFF8FA0B0, a), false);
        }
    }

    /** One equipment slot: arrows cycle through the items of that slot (or none). */
    private final class SlotRow extends Row {
        final String label; final Cosmetics.Slot slot; final Supplier<String> get; final Consumer<String> set;
        SlotRow(String l, Cosmetics.Slot sl, Supplier<String> g, Consumer<String> st) { label = l; slot = sl; get = g; set = st; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, label, x, y, a);
            int arrow = Argb.mulAlpha(Argb.lerp(0xFF6B7B8C, acc, hover), a);
            Ui.text(c, "<", x + w - 134, y + 6, arrow, false);
            Ui.text(c, ">", x + w - 12, y + 6, arrow, false);
            Cosmetics.Item it = Cosmetics.byId(get.get());
            Ui.textCentered(c, Ui.fit(it == null ? "None" : it.name, 100), x + w - 70, y + 6, Argb.mulAlpha(it == null ? 0xFF8FA0B0 : 0xFFFFFFFF, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            if (lx < x + w - 136) return false;
            set.accept(Cosmetics.cycle(slot, get.get(), lx < x + w - 70 ? -1 : 1));
            return true;
        }
    }

    /** Real 3D models of everything equipped, on a mannequin; drag to rotate. */
    private final class CosPreviewRow extends Row {
        private final Preview3D view = new Preview3D();
        CosPreviewRow() { h = 150; }
        @Override boolean draggable() { return true; }
        @Override boolean click(double lx, double ly, int x, int y, int w) { view.dragging = true; return true; }
        @Override void dragBy(double dx, double dy) { view.dragBy(dx, dy); }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            if (dragging != this) view.dragging = false;
            view.tick(dt);
            c.fill(x, y, x + w, y + h, Argb.of(Math.round(90 * a), 6, 9, 14));
            if (!s.cosmetics) { Ui.textCentered(c, "cosmetics are off", x + w / 2, y + 6, Argb.mulAlpha(0xFF8FA0B0, a), false); return; }
            view.drawCosmetics(c, x, y, w, h, s, time, a);
            Ui.text(c, "3D  -  drag to rotate", x + 6, y + h - 12, Argb.mulAlpha(0xFF8FA0B0, a), false);
        }
    }

    private enum CustomTarget { TOP, HORIZON, LIGHT_1, LIGHT_2 }
    private enum CustomWeather {
        NONE, RAIN, SNOW, EMBERS, PETALS;
        static CustomWeather of(String n) { try { return valueOf(n); } catch (RuntimeException e) { return NONE; } }
    }
    private CustomTarget customTarget = CustomTarget.TOP;

    private int customGet() {
        return switch (customTarget) {
            case TOP -> s.customTop; case HORIZON -> s.customHorizon;
            case LIGHT_1 -> s.customLight1; case LIGHT_2 -> s.customLight2;
        };
    }

    private void customSet(int channel, float v) {
        int c = customGet() & 0xFFFFFF;
        int val = Math.max(0, Math.min(255, Math.round(v)));
        int shift = 16 - 8 * channel;
        c = 0xFF000000 | (c & ~(0xFF << shift)) | (val << shift);
        switch (customTarget) {
            case TOP -> s.customTop = c; case HORIZON -> s.customHorizon = c;
            case LIGHT_1 -> s.customLight1 = c; case LIGHT_2 -> s.customLight2 = c;
        }
        s.skyPreset = SkyPreset.CUSTOM_ID; // editing colours selects the custom sky so the change is visible
    }

    private void setCustom(int channel, float v) {
        int c = s.customAccent & 0xFFFFFF;
        int val = Math.max(0, Math.min(255, Math.round(v)));
        int shift = 16 - 8 * channel;
        c = (c & ~(0xFF << shift)) | (val << shift);
        s.customAccent = 0xFF000000 | c;
        s.accentMode = TuneFlowSettings.AccentMode.CUSTOM;
    }

    private Row toggle(String label, BooleanSupplier get, Consumer<Boolean> set) { return new ToggleRow(label, get, set); }
    private Row slider(String label, float min, float max, float step, Supplier<Float> get, Consumer<Float> set, Function<Float, String> fmt) {
        return new SliderRow(label, min, max, step, get, set, fmt);
    }
    private <E extends Enum<E>> Row choice(String label, E[] values, Supplier<E> get, Consumer<E> set) { return new ChoiceRow<>(label, values, get, set); }
    private Row button(String label, Runnable action) { return new ButtonRow(label, action); }
    private Row info(String label, Supplier<String> value) { return new InfoRow(label, value); }

    static String pretty(Enum<?> e) {
        String[] w = e.name().toLowerCase().split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : w) { if (sb.length() > 0) sb.append(' '); sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1)); }
        return sb.toString();
    }

    // ------------------------------------------------------------------ row types

    private abstract static class Row {
        float hover;
        int h = 20;
        abstract void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc);
        boolean click(double lx, double ly, int x, int y, int w) { return false; }
        void drag(double lx, int x, int w) { }
        void dragBy(double dx, double dy) { }
        boolean draggable() { return false; }
        void label(DrawContext c, String text, int x, int y, float a) {
            Ui.text(c, text, x + 8, y + 6, Argb.mulAlpha(0xFFE4EDF4, a), false);
        }
    }

    private final class ToggleRow extends Row {
        final String label; final BooleanSupplier get; final Consumer<Boolean> set; float t = -1f;
        ToggleRow(String l, BooleanSupplier g, Consumer<Boolean> s2) { label = l; get = g; set = s2; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            boolean on = get.getAsBoolean();
            if (t < 0f) t = on ? 1f : 0f;
            t = Easing.damp(t, on ? 1f : 0f, 18f, dt);
            label(c, label, x, y, a);
            int tx = x + w - 36, ty = y + 4;
            Ui.roundRect(c, tx, ty, 28, 12, 6, Argb.mulAlpha(Argb.lerp(0xFF3A4654, acc, t), a));
            int kx = tx + 1 + Math.round(t * 16);
            Ui.roundRect(c, kx, ty + 1, 10, 10, 5, Argb.mulAlpha(0xFFFFFFFF, a));
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) { set.accept(!get.getAsBoolean()); return true; }
    }

    private final class SliderRow extends Row {
        final String label; final float min, max, step; final Supplier<Float> get; final Consumer<Float> set; final Function<Float, String> fmt;
        float shown = Float.NaN;
        SliderRow(String l, float mn, float mx, float st, Supplier<Float> g, Consumer<Float> s2, Function<Float, String> f) {
            label = l; min = mn; max = mx; step = st; get = g; set = s2; fmt = f;
        }
        int x0(int x, int w) { return x + w - 150; }
        int x1(int x, int w) { return x + w - 54; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            float v = get.get();
            if (Float.isNaN(shown)) shown = v;
            shown = Easing.damp(shown, v, 22f, dt);
            float f = Easing.clamp01((shown - min) / (max - min));
            label(c, label, x, y, a);
            int a0 = x0(x, w), a1 = x1(x, w);
            c.fill(a0, y + 9, a1, y + 11, Argb.mulAlpha(0xFF3A4654, a));
            int len = Math.round((a1 - a0) * f);
            c.fill(a0, y + 9, a0 + len, y + 11, Argb.mulAlpha(acc, a));
            Ui.roundRect(c, a0 + len - 2, y + 5, 5, 10, 2, Argb.mulAlpha(0xFFFFFFFF, a));
            Ui.textRight(c, fmt.apply(v), x + w - 6, y + 6, Argb.mulAlpha(0xFFB8C6D3, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) { drag(lx, x, w); return true; }
        @Override boolean draggable() { return true; }
        @Override void drag(double lx, int x, int w) {
            float t = Easing.clamp01((float) ((lx - x0(x, w)) / (x1(x, w) - x0(x, w))));
            float v = min + t * (max - min);
            v = Math.round(v / step) * step;
            set.accept(Math.max(min, Math.min(max, v)));
        }
    }

    private final class ChoiceRow<E extends Enum<E>> extends Row {
        final String label; final E[] values; final Supplier<E> get; final Consumer<E> set;
        ChoiceRow(String l, E[] v, Supplier<E> g, Consumer<E> s2) { label = l; values = v; get = g; set = s2; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, label, x, y, a);
            int cx = x + w - 70;
            int arrow = Argb.mulAlpha(Argb.lerp(0xFF6B7B8C, acc, hover), a);
            Ui.text(c, "<", x + w - 134, y + 6, arrow, false);
            Ui.text(c, ">", x + w - 12, y + 6, arrow, false);
            Ui.textCentered(c, pretty(get.get()), cx, y + 6, Argb.mulAlpha(0xFFFFFFFF, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            if (lx < x + w - 136) return false;
            int i = get.get().ordinal();
            int dir = lx < x + w - 70 ? -1 : 1;
            set.accept(values[Math.floorMod(i + dir, values.length)]);
            return true;
        }
    }

    /** Cycles through all sky presets (by id, so saved configs survive catalogue changes). */
    private final class PresetRow extends Row {
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, "Sky (" + SkyPreset.count() + ")", x, y, a);
            int arrow = Argb.mulAlpha(Argb.lerp(0xFF6B7B8C, acc, hover), a);
            Ui.text(c, "<", x + w - 134, y + 6, arrow, false);
            Ui.text(c, ">", x + w - 12, y + 6, arrow, false);
            Ui.textCentered(c, Ui.fit(SkyPreset.byId(s.skyPreset).name, 100), x + w - 70, y + 6, Argb.mulAlpha(0xFFFFFFFF, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            if (lx < x + w - 136) return false;
            int i = SkyPreset.indexOf(s.skyPreset);
            s.skyPreset = SkyPreset.at(i + (lx < x + w - 70 ? -1 : 1)).id;
            return true;
        }
    }

    private final class ButtonRow extends Row {
        final String label; final Runnable action;
        ButtonRow(String l, Runnable a) { label = l; action = a; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            Ui.roundRect(c, x, y, w, h, 3, Argb.mulAlpha(acc, (0.10f + 0.28f * hover) * a));
            Ui.textCentered(c, label, x + w / 2, y + 6, Argb.mulAlpha(0xFFFFFFFF, a), false);
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) { action.run(); return true; }
    }

    private final class ButtonsRow extends Row {
        final String[] labels; final Runnable[] actions;
        ButtonsRow(String[] l, Runnable[] a) { labels = l; actions = a; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            int n = labels.length, bw = (w - (n - 1) * 4) / n;
            for (int i = 0; i < n; i++) {
                int bx = x + i * (bw + 4);
                Ui.roundRect(c, bx, y + 1, bw, h - 2, 3, Argb.mulAlpha(acc, (0.14f + 0.22f * hover) * a));
                Ui.textCentered(c, labels[i], bx + bw / 2, y + 6, Argb.mulAlpha(0xFFFFFFFF, a), false);
            }
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            int n = labels.length, bw = (w - (n - 1) * 4) / n;
            int i = Math.min(n - 1, Math.max(0, (int) ((lx - x) / (bw + 4))));
            actions[i].run();
            return true;
        }
    }

    private final class InfoRow extends Row {
        final String label; final Supplier<String> value;
        InfoRow(String l, Supplier<String> v) { label = l; value = v; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, label, x, y, a);
            Ui.textRight(c, value.get(), x + w - 8, y + 6, Argb.mulAlpha(0xFF9FB1C2, a), false);
        }
    }

    private final class SwatchRow extends Row {
        SwatchRow() { h = 24; }
        @Override void draw(DrawContext c, int x, int y, int w, float a, float dt, int acc) {
            label(c, "Presets", x, y + 2, a);
            for (int i = 0; i < TuneFlowSettings.PRESET_COLORS.length; i++) {
                int sx = x + w - 8 - (TuneFlowSettings.PRESET_COLORS.length - i) * 18, sy = y + 4;
                boolean sel = s.accentMode == TuneFlowSettings.AccentMode.PRESET && s.accentPreset == i;
                if (sel) Ui.roundRect(c, sx - 2, sy - 2, 18, 18, 4, Argb.mulAlpha(0xFFFFFFFF, a));
                Ui.roundRect(c, sx, sy, 14, 14, 3, Argb.mulAlpha(TuneFlowSettings.PRESET_COLORS[i], a));
            }
        }
        @Override boolean click(double lx, double ly, int x, int y, int w) {
            int n = TuneFlowSettings.PRESET_COLORS.length;
            for (int i = 0; i < n; i++) {
                int sx = x + w - 8 - (n - i) * 18;
                if (lx >= sx - 2 && lx < sx + 16) { s.accentPreset = i; s.accentMode = TuneFlowSettings.AccentMode.PRESET; return true; }
            }
            return false;
        }
    }
}
