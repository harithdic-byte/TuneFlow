package com.tuneflow.core.fx;

/** The eight kill effects. Pure data; drawing lives in client.fx.KillFxScene. */
public enum KillEffect {
    LIGHTNING("lightning", "Lightning strike", 0xFF9FC8FF, 1.1f),
    CLAWS("claws", "Claw slashes", 0xFFFF4D5A, 0.9f),
    CHAINS("chains", "Chains of the deep", 0xFFB8C4D0, 1.6f),
    FLAMES("flames", "Inferno", 0xFFFF8A2A, 1.5f),
    SHADOWS("shadows", "Shadow tendrils", 0xFF8A5CFF, 1.6f),
    GIANT_HAND("giant_hand", "Giant hand", 0xFFE8B890, 1.7f),
    VOID("void", "Void collapse", 0xFFB060FF, 1.7f),
    SHATTER("shatter", "Crystal shatter", 0xFF7FF0FF, 1.3f);

    public final String id, label;
    public final int defaultColor;
    public final float seconds;

    KillEffect(String id, String label, int color, float seconds) {
        this.id = id; this.label = label; this.defaultColor = color; this.seconds = seconds;
    }

    public static KillEffect byId(String id) {
        if (id != null) for (KillEffect e : values()) if (e.id.equals(id)) return e;
        return LIGHTNING;
    }

    public static boolean isRandom(String id) { return "random".equals(id); }

    /** Next id when cycling through "random" + all effects. */
    public static String cycle(String id, int dir) {
        int n = values().length + 1;
        int cur = isRandom(id) ? 0 : byId(id).ordinal() + 1;
        int nx = Math.floorMod(cur + dir, n);
        return nx == 0 ? "random" : values()[nx - 1].id;
    }
}
