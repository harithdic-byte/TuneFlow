package com.tuneflow.core.cosmetic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Catalogue of original pixel-art cosmetics. Each item is a small character grid ('.' = empty,
 * 'a'..'e' = palette index; 'a' is the tintable main colour, 'b' its shade) plus placement data.
 */
public final class Cosmetics {
    private Cosmetics() {}

    public enum Slot { HEAD, FACE, BACK, SHOULDER, PET }
    public enum Anim { NONE, FLAP, FLICKER, BOB }

    public static final class Item {
        public final String id, name;
        public final Slot slot;
        public final String[] rows;
        public final int[] palette;
        public final float width;      // world width in blocks
        public final float right, up, forward; // offset from the feet in the body frame (blocks)
        public final boolean mirror;   // art is one side; draw it mirrored on the other side (wings)
        public final Anim anim;
        public final int cols, rowsN;

        Item(String id, String name, Slot slot, float width, float right, float up, float forward, boolean mirror,
             Anim anim, int[] palette, String... rows) {
            this.id = id; this.name = name; this.slot = slot; this.width = width;
            this.right = right; this.up = up; this.forward = forward; this.mirror = mirror; this.anim = anim;
            this.palette = palette; this.rows = rows;
            int w = 0;
            for (String r : rows) w = Math.max(w, r.length());
            this.cols = w; this.rowsN = rows.length;
        }

        public char at(int col, int row) {
            String r = rows[row];
            return col < r.length() ? r.charAt(col) : '.';
        }

        public float heightBlocks() { return width * rowsN / Math.max(1, cols); }
    }

    private static final List<Item> ALL = new ArrayList<>();

    private static void add(String id, String name, Slot s, float w, float right, float up, float fwd, boolean mirror,
                            Anim a, int[] pal, String... rows) {
        ALL.add(new Item(id, name, s, w, right, up, fwd, mirror, a, pal, rows));
    }

    private static int[] pal(int a, int b, int c, int d, int e) { return new int[] { a | 0xFF000000, b | 0xFF000000, c | 0xFF000000, d | 0xFF000000, e | 0xFF000000 }; }

    static {
        // ---- head (offsets: up = centre height above feet)
        add("halo", "Halo", Slot.HEAD, 0.62f, 0, 2.02f, 0, false, Anim.BOB, pal(0xFFD84A, 0xC9A02A, 0xFFF3A8, 0, 0),
            "..aaaaaa..", ".a......a.", "..aaaaaa..");
        add("crown", "Crown", Slot.HEAD, 0.55f, 0, 2.0f, 0, false, Anim.NONE, pal(0xFFC93C, 0xC99A1E, 0xE04A5A, 0x4AC8FF, 0),
            "a...a...a", "aa.aaa.aa", "aaaaaaaaa", "acaabaada", "bbbbbbbbb");
        add("top_hat", "Top hat", Slot.HEAD, 0.62f, 0, 2.08f, 0, false, Anim.NONE, pal(0x2B2B33, 0x1B1B22, 0xD04A5A, 0, 0),
            "..aaaaaa..", "..aaaaaa..", "..aaaaaa..", "..cccccc..", "..aaaaaa..", "bbbbbbbbbb");
        add("cat_ears", "Cat ears", Slot.HEAD, 0.6f, 0, 1.95f, 0, false, Anim.NONE, pal(0x3A3A48, 0x2A2A34, 0xFF9EB8, 0, 0),
            "aa......aa", "aca....aca", "bbbbbbbbbb");
        add("devil_horns", "Devil horns", Slot.HEAD, 0.6f, 0, 1.97f, 0, false, Anim.NONE, pal(0xE02A3A, 0xA01624, 0, 0, 0),
            "a........a", "aa......aa", ".aa....aa.", "..a....a..");
        add("wizard_hat", "Wizard hat", Slot.HEAD, 0.66f, 0, 2.2f, 0, false, Anim.NONE, pal(0x5A3CC8, 0x3A2490, 0xFFD84A, 0, 0),
            "....a....", "...aca...", "...aaa...", "..aaaaa..", "..aabaa..", ".aaaaaaa.", ".aaaaaaa.", "bbbbbbbbb");
        add("party_hat", "Party hat", Slot.HEAD, 0.4f, 0.05f, 2.1f, 0, false, Anim.NONE, pal(0xFF5AA8, 0xC93C80, 0xFFE04A, 0, 0),
            "...a...", "...c...", "..aca..", "..cac..", ".acaca.", ".cacac.", "bbbbbbb");
        add("headphones", "Headphones", Slot.HEAD, 0.72f, 0, 1.55f, 0, false, Anim.NONE, pal(0x27D9E8, 0x1AA0AE, 0x2B2B33, 0, 0),
            "..ccccccc..", ".c.......c.", "c.........c", "aaa.....aaa", "aaa.....aaa", "bbb.....bbb");
        // ---- face
        add("shades", "Pixel shades", Slot.FACE, 0.52f, 0, 1.64f, 0.3f, false, Anim.NONE, pal(0x15151C, 0x0A0A10, 0x4A4A66, 0, 0),
            "bbbbbbbbb", "baaabaaab", ".acc.acc.");
        add("round_glasses", "Round glasses", Slot.FACE, 0.56f, 0, 1.64f, 0.3f, false, Anim.NONE, pal(0xC8A24A, 0x8A6C24, 0xCFEFFF, 0, 0),
            ".aaa...aaa.", "a.cc.a.cc.a", "a.cc.a.cc.a", ".aaa...aaa.");
        add("ninja_band", "Ninja band", Slot.FACE, 0.56f, 0, 1.78f, 0.3f, false, Anim.NONE, pal(0xE02A3A, 0xA01624, 0, 0, 0),
            "aaaaaaaaaaa", "aaaaaaaaaaa", ".........bb");
        add("clown_nose", "Clown nose", Slot.FACE, 0.16f, 0, 1.55f, 0.32f, false, Anim.NONE, pal(0xFF3A3A, 0xC01818, 0xFFB0B0, 0, 0),
            ".a.", "aca", ".b.");
        // ---- back
        add("angel_wings", "Angel wings", Slot.BACK, 0.62f, 0.02f, 1.3f, -0.28f, true, Anim.FLAP, pal(0xFFFFFF, 0xCFD8F0, 0, 0, 0),
            "aa......", "aaaa....", "aaaaaa..", "aaaaaaaa", "baaaaaaa", ".bbaaaaa", "...bbaaa", ".....bba");
        add("dragon_wings", "Dragon wings", Slot.BACK, 0.7f, 0.02f, 1.3f, -0.28f, true, Anim.FLAP, pal(0x2FA84A, 0x1E7A34, 0, 0, 0),
            "a.a.a...", "aaaaaa..", "abaabaa.", "aabbaaaa", ".abaabaa", "..abaa.a", "...a...a");
        add("bat_wings", "Bat wings", Slot.BACK, 0.6f, 0.02f, 1.3f, -0.28f, true, Anim.FLAP, pal(0x3A2A4A, 0x241830, 0, 0, 0),
            "a.......", "aa..a...", "aaa.aa..", "aabaaba.", "a.abaa.a", "...a...a");
        add("cape", "Cape", Slot.BACK, 0.5f, 0, 1.0f, -0.3f, false, Anim.NONE, pal(0xC8283C, 0x8A1424, 0, 0, 0),
            "bbbbbbbb", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", "aaaaaaaa", ".aaaaaa.", "..a..a..");
        add("jetpack", "Jetpack", Slot.BACK, 0.36f, 0, 1.1f, -0.3f, false, Anim.FLICKER, pal(0x9AA4B0, 0x5E6672, 0, 0xFF8A2A, 0),
            "bbbbbb", "baabaa", "baabaa", "baabaa", "bbbbbb", ".dd.dd");
        // ---- shoulder
        add("parrot", "Parrot", Slot.SHOULDER, 0.26f, 0.42f, 1.55f, 0, false, Anim.BOB, pal(0xE03A3A, 0x2A6CE0, 0xFFFFFF, 0xFFC93C, 0),
            "..aaa.", ".aaaaa", ".acadd", ".aaaa.", "..aab.", "..bb..", "..b.b.");
        add("mini_cat", "Mini cat", Slot.SHOULDER, 0.3f, 0.42f, 1.5f, 0, false, Anim.NONE, pal(0xF0A040, 0xB87A24, 0x222222, 0, 0),
            "a.....a", "aaaaaaa", "acaaaca", "aaaaaaa", ".aaaaa.", ".a...a.");
        add("ghost", "Little ghost", Slot.SHOULDER, 0.28f, 0.42f, 1.6f, 0, false, Anim.BOB, pal(0xF0F4FF, 0xC0C8E0, 0x2A2A44, 0, 0),
            ".aaaa.", "aaaaaa", "acaaca", "aaaaaa", "aaaaaa", "aaaaaa", "a.aa.a");
        // ---- pets (follow in world space)
        add("slime", "Slime", Slot.PET, 0.5f, 0, 0, 0, false, Anim.BOB, pal(0x5AD65A, 0x2E9A3A, 0x15301A, 0, 0),
            "..aaaa..", ".aaaaaa.", "aacaacaa", "aaaaaaaa", "aaabbaaa", ".aaaaaa.");
        add("wisp", "Wisp", Slot.PET, 0.45f, 0, 0, 0, false, Anim.FLICKER, pal(0x4AE0FF, 0x2A9AC8, 0xFFFFFF, 0, 0),
            "...a...", "..aaa..", ".aaaaa.", "aaacaaa", ".aaaaa.", "..aaa..", "...a...");
        add("kitten", "Kitten", Slot.PET, 0.5f, 0, 0, 0, false, Anim.BOB, pal(0xF0B070, 0xB88048, 0x222222, 0xFF8AA0, 0),
            "a......a", "aa....aa", "aaaaaaaa", "acaaaaca", "aaaddaaa", ".aaaaaa.", "..a..a..");
        add("mini_dragon", "Mini dragon", Slot.PET, 0.55f, 0, 0, 0, false, Anim.BOB, pal(0x9A5AFF, 0x6A34C8, 0xFFE04A, 0, 0),
            "a......a", "aa....aa", ".aaaaaa.", "aacaacaa", ".aaaaaa.", "abaaaaba", "..a..a..");
    }

    public static List<Item> all() { return Collections.unmodifiableList(ALL); }

    public static Item byId(String id) {
        if (id != null) for (Item i : ALL) if (i.id.equals(id)) return i;
        return null;
    }

    public static List<Item> forSlot(Slot s) {
        List<Item> r = new ArrayList<>();
        for (Item i : ALL) if (i.slot == s) r.add(i);
        return r;
    }

    /** Next item id in the slot (index -1 = nothing equipped). */
    public static String cycle(Slot s, String current, int dir) {
        List<Item> l = forSlot(s);
        int cur = -1;
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(current)) cur = i;
        int n = l.size() + 1;
        int nx = Math.floorMod(cur + 1 + dir, n) - 1;
        return nx < 0 ? "" : l.get(nx).id;
    }
}
