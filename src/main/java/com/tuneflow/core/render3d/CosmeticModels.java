package com.tuneflow.core.render3d;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.cosmetic.Cosmetics;

/**
 * Real 3D models for the 22 cosmetics. Grid art is turned into voxel geometry: extruded (wings, glasses, pets...),
 * revolved (hats) or built by hand (halo, crown, headphones, nose, band). Local origin = centre of the item,
 * +Z = forward, +Y = up, size in blocks.
 */
public final class CosmeticModels {
    private CosmeticModels() {}

    public static int color(Cosmetics.Item it, char ch, boolean tint, int tintColor) {
        int idx = ch - 'a';
        if (idx < 0 || idx >= it.palette.length) return 0;
        if (tint && idx == 0) return Argb.opaque(tintColor);
        if (tint && idx == 1) return Argb.opaque(Argb.lerp(tintColor, 0xFF000000, 0.3f));
        return it.palette[idx];
    }

    private static boolean glowCell(Cosmetics.Item it, char ch) {
        return switch (it.id) {
            case "halo", "wisp" -> true;
            case "jetpack" -> ch == 'd';
            default -> false;
        };
    }

    private static float alphaFor(Cosmetics.Item it, double t) {
        return switch (it.id) {
            case "wisp" -> 0.7f + 0.2f * (float) Math.sin(t * 13);
            case "ghost" -> 0.82f;
            case "slime" -> 0.88f;
            case "jetpack" -> 1f;
            default -> 1f;
        };
    }

    /** Builds the item at the current emitter transform. {@code size} = user size multiplier. */
    public static void build(Emitter e, Cosmetics.Item it, boolean tint, int tintColor, float size, double t) {
        float width = it.width * size;
        float cell = width / it.cols;
        float prevA = e.alpha();
        e.alpha(prevA * alphaFor(it, t));
        switch (it.id) {
            case "halo" -> halo(e, it, tint, tintColor, width, t);
            case "crown" -> crown(e, it, tint, tintColor, width);
            case "headphones" -> headphones(e, it, tint, tintColor, width);
            case "ninja_band" -> band(e, it, tint, tintColor, width);
            case "clown_nose" -> e.sphere(width * 0.5f, 5, 8, color(it, 'a', tint, tintColor), false);
            case "top_hat", "wizard_hat", "party_hat" -> revolve(e, it, tint, tintColor, cell);
            default -> {
                switch (it.slot) {
                    case BACK -> back(e, it, tint, tintColor, cell, t);
                    default -> extrude(e, it, tint, tintColor, cell, depthFor(it, cell, width));
                }
            }
        }
        e.alpha(prevA);
    }

    private static float depthFor(Cosmetics.Item it, float cell, float width) {
        return switch (it.slot) {
            case HEAD -> cell * 1.6f;                 // ears / horns
            case FACE -> cell * 1.3f;
            default -> width * 0.75f;                 // shoulder pets and world pets
        };
    }

    /** Row-merged voxel slab of the grid, centred, extruded along Z. */
    private static void extrude(Emitter e, Cosmetics.Item it, boolean tint, int tc, float cell, float depth) {
        float x0 = -it.cols * cell / 2f, y0 = it.rowsN * cell / 2f;
        for (int r = 0; r < it.rowsN; r++) {
            int c = 0;
            while (c < it.cols) {
                char ch = it.at(c, r);
                if (ch == '.') { c++; continue; }
                int s = c;
                while (c < it.cols && it.at(c, r) == ch) c++;
                float w = (c - s) * cell;
                e.box(x0 + s * cell + w / 2f, y0 - (r + 0.5f) * cell, 0, w, cell, depth, color(it, ch, tint, tc), glowCell(it, ch));
            }
        }
    }

    /** Turns the grid into a solid of revolution (stepped cone / cylinder): each row is a ring of boxes. */
    private static void revolve(Emitter e, Cosmetics.Item it, boolean tint, int tc, float cell) {
        float y0 = it.rowsN * cell / 2f;
        float cx = it.cols / 2f;
        for (int r = 0; r < it.rowsN; r++) {
            int hi = -1, lo = it.cols;
            char ch = 'a';
            for (int c = 0; c < it.cols; c++) if (it.at(c, r) != '.') { lo = Math.min(lo, c); hi = Math.max(hi, c); ch = it.at(c, r); }
            if (hi < 0) continue;
            float outer = Math.max(hi + 1 - cx, cx - lo) * cell;
            // dominant colour of the row = the most common char
            int[] cnt = new int[8];
            for (int c = lo; c <= hi; c++) { int i = it.at(c, r) - 'a'; if (i >= 0 && i < 8) cnt[i]++; }
            int best = 0; for (int i = 1; i < 8; i++) if (cnt[i] > cnt[best]) best = i;
            ch = (char) ('a' + best);
            int col = color(it, ch, tint, tc);
            int n = Math.max(8, Math.round(outer * 2.4f / cell));
            float seg = (float) (2 * Math.PI * outer / n) * 1.15f;
            float yy = y0 - (r + 0.5f) * cell;
            float rad = outer * 0.5f;
            for (int i = 0; i < n; i++) {
                double a = 2 * Math.PI * i / n;
                e.push().translate((float) Math.cos(a) * rad, yy, (float) Math.sin(a) * rad).rotY((float) (-Math.toDegrees(a)));
                e.box(0, 0, 0, outer, cell, seg, col, false);
                e.pop();
            }
            // accent cells ('c' stripes/gems) as a thin ring on the outside
        }
    }

    private static void halo(Emitter e, Cosmetics.Item it, boolean tint, int tc, float width, double t) {
        int col = color(it, 'a', tint, tc);
        float r = width * 0.5f;
        int n = 18;
        e.push().rotY((float) (t * 40));
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            e.push().translate((float) Math.cos(a) * r, 0, (float) Math.sin(a) * r).rotY((float) (-Math.toDegrees(a)));
            e.box(0, 0, 0, width * 0.08f, width * 0.08f, (float) (2 * Math.PI * r / n) * 1.1f, i % 6 == 0 ? Argb.lerp(col, 0xFFFFFFFF, 0.6f) : col, true);
            e.pop();
        }
        e.pop();
    }

    private static void crown(Emitter e, Cosmetics.Item it, boolean tint, int tc, float width) {
        int gold = color(it, 'a', tint, tc), shade = color(it, 'b', tint, tc);
        float r = width * 0.5f, band = width * 0.18f;
        int n = 8;
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            e.push().translate((float) Math.cos(a) * r, -band * 0.5f, (float) Math.sin(a) * r).rotY((float) (-Math.toDegrees(a)));
            e.box(0, 0, 0, width * 0.1f, band, (float) (2 * Math.PI * r / n) * 1.1f, shade, false);
            // spike
            e.box(0, band * 0.9f, 0, width * 0.1f, band * 1.4f, width * 0.11f, gold, false);
            e.pop();
            if (i % 2 == 0) {
                e.push().translate((float) Math.cos(a) * (r + width * 0.05f), -band * 0.5f, (float) Math.sin(a) * (r + width * 0.05f));
                e.cube(0, 0, 0, width * 0.07f, color(it, i % 4 == 0 ? 'c' : 'd', tint, tc), true);
                e.pop();
            }
        }
    }

    private static void headphones(Emitter e, Cosmetics.Item it, boolean tint, int tc, float width) {
        int cup = color(it, 'a', tint, tc), cush = color(it, 'b', tint, tc), band = color(it, 'c', tint, tc);
        float r = width * 0.5f, th = width * 0.07f;
        int n = 10;
        float px = -r, py = 0;
        for (int i = 1; i <= n; i++) {
            double a = Math.PI - Math.PI * i / n;
            float x = (float) Math.cos(a) * r, y = (float) Math.sin(a) * r * 1.0f;
            e.line(px, py, 0, x, y, 0, th, band, false);
            px = x; py = y;
        }
        for (int sd = -1; sd <= 1; sd += 2) {
            e.box(sd * (r + width * 0.02f), 0, 0, width * 0.14f, width * 0.3f, width * 0.3f, cup, false);
            e.box(sd * (r - width * 0.06f), 0, 0, width * 0.06f, width * 0.26f, width * 0.26f, cush, false);
        }
    }

    private static void band(Emitter e, Cosmetics.Item it, boolean tint, int tc, float width) {
        int col = color(it, 'a', tint, tc), sh = color(it, 'b', tint, tc);
        float w = width, d = width * 0.95f, th = width * 0.17f;
        e.box(0, 0, d / 2, w, th, 0.04f, col, false);
        e.box(0, 0, -d / 2, w, th, 0.04f, col, false);
        e.box(w / 2, 0, 0, 0.04f, th, d, col, false);
        e.box(-w / 2, 0, 0, 0.04f, th, d, col, false);
        e.box(-w * 0.55f, -th * 0.5f, -d / 2 - 0.05f, w * 0.18f, th * 1.8f, 0.05f, sh, false);
        e.box(-w * 0.62f, -th * 1.2f, -d / 2 - 0.12f, w * 0.14f, th * 1.8f, 0.05f, sh, false);
    }

    /** Wings, cape, jetpack. */
    private static void back(Emitter e, Cosmetics.Item it, boolean tint, int tc, float cell, double t) {
        if (it.mirror) {
            float gap = cell * 0.6f;
            float flap = 12f + 32f * (0.5f + 0.5f * (float) Math.sin(t * 4.4));
            for (int sd = -1; sd <= 1; sd += 2) {
                e.push().translate(sd * gap, -it.rowsN * cell * 0.25f, 0).rotZ(sd * flap).rotY(sd * -12f);
                // wing art: col 0 at the hinge, extends outwards (+x for sd=1)
                float y0 = it.rowsN * cell / 2f + it.rowsN * cell * 0.25f;
                for (int r = 0; r < it.rowsN; r++) {
                    int c = 0;
                    while (c < it.cols) {
                        char ch = it.at(c, r);
                        if (ch == '.') { c++; continue; }
                        int s = c;
                        while (c < it.cols && it.at(c, r) == ch) c++;
                        float w = (c - s) * cell;
                        float cxm = sd * ((s * cell) + w / 2f);
                        e.box(cxm, y0 - (r + 0.5f) * cell - it.rowsN * cell * 0.5f + it.rowsN * cell * 0.25f, 0, w, cell, cell * 0.55f, color(it, ch, tint, tc), false);
                    }
                }
                e.pop();
            }
        } else if (it.id.equals("cape")) {
            // cape hangs from the shoulders and sways: each row is a slab with increasing swing
            float y0 = it.rowsN * cell / 2f;
            for (int r = 0; r < it.rowsN; r++) {
                float swing = (float) Math.sin(t * 2.2 + r * 0.5) * 3f * r / it.rowsN + r * 1.5f;
                e.push().translate(0, y0 - (r + 0.5f) * cell, -r * cell * 0.12f).rotX(swing * 0.0f);
                int c = 0;
                while (c < it.cols) {
                    char ch = it.at(c, r);
                    if (ch == '.') { c++; continue; }
                    int s = c;
                    while (c < it.cols && it.at(c, r) == ch) c++;
                    float w = (c - s) * cell;
                    e.box(-it.cols * cell / 2f + s * cell + w / 2f, 0, 0, w, cell, cell * 0.6f, color(it, ch, tint, tc), false);
                }
                e.pop();
            }
        } else {
            float flick = 0.7f + 0.3f * (float) Math.sin(t * 17);
            e.push().alpha(e.alpha()).scale(1f, 1f, 1f);
            extrude(e, it, tint, tc, cell, it.cols * cell * 0.9f);
            e.pop();
            for (int sd = -1; sd <= 1; sd += 2) {
                e.push().translate(sd * cell * 1.5f, -it.rowsN * cell * 0.5f - cell * (1f + flick), 0);
                e.box(0, 0, 0, cell * 1.4f, cell * 2f * flick, cell * 1.4f, Argb.lerp(color(it, 'd', tint, tc), 0xFFFFE070, 0.4f), true);
                e.pop();
            }
        }
    }
}
