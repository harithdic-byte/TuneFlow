package com.tuneflow.core.hud;

import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.anim.Spring;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.settings.TuneFlowSettings;

/**
 * The HUD's brain: decides when the card is visible and produces smooth animation values.
 * No Minecraft types here, so it is fully unit-testable.
 *
 * Visibility is one continuous progress value {@code vis} in [0,1]. It moves towards 1 while the HUD
 * is wanted and towards 0 otherwise, so interrupting an animation midway never "pops".
 */
public final class HudController {
    public enum Phase { HIDDEN, ENTERING, VISIBLE, EXITING }

    public static final float ENTER_SEC = 0.60f;
    public static final float EXIT_SEC = 0.42f;
    public static final float SONG_SEC = 0.70f;

    /** Output of one update. The same instance is reused every frame (do not keep references). */
    public static final class Frame {
        public Phase phase = Phase.HIDDEN;
        public boolean visible;
        /** Fade 0..1 (already eased). */
        public float alpha;
        /** Slide-in progress 0..1 (0 = fully off its edge). */
        public float slide;
        /** Pop scale multiplier (1 when no pop). */
        public float scale = 1f;
        /** 0 = compact pill, 1 = expanded card (spring, may overshoot slightly). */
        public float expand;
        /** Song transition 0..1 (1 = finished / not active). */
        public float songT = 1f;
        public TrackSnapshot cur;
        /** Previous track while a transition runs, else null. */
        public TrackSnapshot prev;
    }

    private float vis;
    private boolean wasEntering = true;
    private float idle;
    private String lastKey;
    private boolean lastPlaying;
    private TrackSnapshot shown;
    private TrackSnapshot outgoing;
    private float songT = 1f;
    private final Spring expand = Spring.soft(0f, 150f, 0.78f);
    private final Frame frame = new Frame();

    /** Call when the user does something that should make an AUTO HUD appear (peek key, open menu...). */
    public void poke() { idle = 0f; }

    public Frame update(float dt, TrackSnapshot t, TuneFlowSettings s, boolean forceShow, boolean hasLyrics) {
        dt = Math.min(Math.max(dt, 0f), 0.25f);
        float speed = Math.max(0.25f, s.animSpeed);
        float dtA = dt * speed;

        boolean connected = t != null && t.hasTrack();
        String key = connected ? t.key() : "";

        // ---- events that grab attention (AUTO mode) / start a transition
        if (connected) {
            boolean changed = lastKey == null || !key.equals(lastKey);
            boolean toggled = lastKey != null && !changed && lastPlaying != t.isPlaying();
            if (changed) {
                if (shown != null && shown.hasTrack() && lastKey != null && !lastKey.isEmpty() && vis > 0.05f) {
                    outgoing = shown;
                    songT = 0f;
                }
                idle = 0f;
            } else if (toggled) {
                idle = 0f;
            }
            shown = t;
            lastKey = key;
            lastPlaying = t.isPlaying();
        }
        // When disconnected we deliberately keep `shown`/`lastKey` so the card can slide out with content.
        idle += dt;

        boolean want;
        if (s.hudMode == TuneFlowSettings.HudMode.OFF) want = forceShow;
        else if (forceShow) want = true;
        else if (s.hudMode == TuneFlowSettings.HudMode.ALWAYS) want = connected;
        else want = connected && idle < s.autoHideSec;

        // ---- visibility progress
        if (want) {
            wasEntering = true;
            vis = Math.min(1f, vis + dtA / ENTER_SEC);
        } else {
            wasEntering = false;
            vis = Math.max(0f, vis - dtA / EXIT_SEC);
        }

        // ---- song transition progress
        if (songT < 1f) {
            songT = Math.min(1f, songT + dtA / SONG_SEC);
            if (songT >= 1f) outgoing = null;
        }

        // ---- compact <-> expanded morph
        boolean wantExpanded = switch (s.layout) {
            case COMPACT -> false;
            case EXPANDED -> true;
            case AUTO -> hasLyrics && s.showLyrics && !s.lyricsHud;
        };
        expand.target = wantExpanded ? 1f : 0f;
        if (s.reducedMotion) { expand.snap(expand.target); } else { expand.update(dtA); }

        // ---- fill frame
        Frame f = frame;
        f.cur = shown;
        f.prev = songT < 1f ? outgoing : null;
        f.songT = songT;
        f.expand = Math.max(-0.02f, Math.min(1.04f, expand.value));
        f.visible = vis > 0.001f;
        f.phase = vis <= 0.001f ? Phase.HIDDEN : (vis >= 0.999f && want ? Phase.VISIBLE : (want ? Phase.ENTERING : Phase.EXITING));

        float eased = wasEntering ? Easing.outQuint(vis) : Easing.inOutCubic(vis);
        f.alpha = s.reducedMotion ? vis : Easing.outCubic(Math.min(1f, vis * 1.35f));
        f.slide = s.reducedMotion ? 1f : eased;
        f.scale = 1f;
        if (!s.reducedMotion && s.enterAnim == TuneFlowSettings.EnterAnim.POP) {
            f.scale = 0.88f + 0.12f * Easing.outBack(vis, 1.7f);
            f.slide = 1f; // pop scales in place
        } else if (s.enterAnim == TuneFlowSettings.EnterAnim.FADE) {
            f.slide = 1f;
        }
        return f;
    }

    public float visibility() { return vis; }
}
