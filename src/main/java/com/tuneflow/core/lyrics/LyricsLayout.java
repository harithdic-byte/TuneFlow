package com.tuneflow.core.lyrics;

/**
 * Pure placement maths for the lyrics block, so "never over the hotbar, never off screen" is unit-tested.
 * Coordinates are GUI pixels; the block is described by the centre of the current line and its vertical extent.
 */
public final class LyricsLayout {
    /** Hotbar (182 wide) plus the health/hunger/xp rows above it, in GUI px from the bottom edge. */
    public static final int HOTBAR_HALF_W = 92, HOTBAR_ZONE = 58;

    public record Place(int cx, int cy) {}

    private LyricsLayout() {}

    /** Centre of the current line before the safety clamp. */
    public static Place base(LyricsConfig c, int sw, int sh) {
        int cx = Math.round(sw * c.x);
        int cy;
        switch (c.place) {
            case TOP -> { cx = sw / 2; cy = Math.round(sh * 0.14f); }
            case MIDDLE -> { cx = sw / 2; cy = Math.round(sh * 0.55f); }
            case BOTTOM -> { cx = sw / 2; cy = sh - c.bottomMargin; }
            default -> cy = Math.round(sh * c.y);
        }
        return new Place(cx, cy);
    }

    /**
     * Shifts the block up when it would touch the hotbar zone, and keeps it fully on screen.
     * @param above    height of the block above the current line's centre
     * @param below    height of the block below the current line's centre
     * @param halfWidth half of the block's width
     */
    public static Place clamp(Place p, int sw, int sh, int above, int below, int halfWidth) {
        int cx = Math.max(halfWidth, Math.min(sw - halfWidth, p.cx));
        if (sw < 2 * halfWidth) cx = sw / 2;
        int cy = p.cy;
        boolean overHotbar = Math.abs(cx - sw / 2) < HOTBAR_HALF_W + halfWidth;
        int bottomLimit = overHotbar ? sh - HOTBAR_ZONE : sh - 2;
        if (cy + below > bottomLimit) cy = bottomLimit - below;
        if (cy - above < 2) cy = above + 2;
        return new Place(cx, cy);
    }
}
