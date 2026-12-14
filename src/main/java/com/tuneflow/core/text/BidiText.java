package com.tuneflow.core.text;

import java.text.Bidi;

/**
 * Turns logical Arabic / Hebrew text into the string Minecraft must draw left-to-right:
 * (1) Arabic letters are replaced by their contextual presentation forms (isolated / initial / medial / final,
 * lam-alef ligatures) so they join instead of appearing as separate letters, and (2) the runs are reordered
 * with the Unicode bidi algorithm so right-to-left text is not mirrored. Pure Java, no ICU needed.
 * Text without any RTL character is returned untouched (fast path, no allocation).
 */
public final class BidiText {
    private BidiText() {}

    /** iso, final, initial, medial for letters U+0621..U+064A (0 = form does not exist). */
    private static final int[][] MAIN = new int[0x64B - 0x621][];
    private static final java.util.Map<Integer, int[]> EXTRA = new java.util.HashMap<>();

    private static void m(int base, int iso, int fin, int ini, int med) { MAIN[base - 0x621] = new int[]{iso, fin, ini, med}; }

    static {
        m(0x621, 0xFE80, 0, 0, 0);
        m(0x622, 0xFE81, 0xFE82, 0, 0); m(0x623, 0xFE83, 0xFE84, 0, 0); m(0x624, 0xFE85, 0xFE86, 0, 0);
        m(0x625, 0xFE87, 0xFE88, 0, 0); m(0x626, 0xFE89, 0xFE8A, 0xFE8B, 0xFE8C); m(0x627, 0xFE8D, 0xFE8E, 0, 0);
        m(0x628, 0xFE8F, 0xFE90, 0xFE91, 0xFE92); m(0x629, 0xFE93, 0xFE94, 0, 0);
        m(0x62A, 0xFE95, 0xFE96, 0xFE97, 0xFE98); m(0x62B, 0xFE99, 0xFE9A, 0xFE9B, 0xFE9C);
        m(0x62C, 0xFE9D, 0xFE9E, 0xFE9F, 0xFEA0); m(0x62D, 0xFEA1, 0xFEA2, 0xFEA3, 0xFEA4);
        m(0x62E, 0xFEA5, 0xFEA6, 0xFEA7, 0xFEA8); m(0x62F, 0xFEA9, 0xFEAA, 0, 0); m(0x630, 0xFEAB, 0xFEAC, 0, 0);
        m(0x631, 0xFEAD, 0xFEAE, 0, 0); m(0x632, 0xFEAF, 0xFEB0, 0, 0);
        m(0x633, 0xFEB1, 0xFEB2, 0xFEB3, 0xFEB4); m(0x634, 0xFEB5, 0xFEB6, 0xFEB7, 0xFEB8);
        m(0x635, 0xFEB9, 0xFEBA, 0xFEBB, 0xFEBC); m(0x636, 0xFEBD, 0xFEBE, 0xFEBF, 0xFEC0);
        m(0x637, 0xFEC1, 0xFEC2, 0xFEC3, 0xFEC4); m(0x638, 0xFEC5, 0xFEC6, 0xFEC7, 0xFEC8);
        m(0x639, 0xFEC9, 0xFECA, 0xFECB, 0xFECC); m(0x63A, 0xFECD, 0xFECE, 0xFECF, 0xFED0);
        m(0x641, 0xFED1, 0xFED2, 0xFED3, 0xFED4); m(0x642, 0xFED5, 0xFED6, 0xFED7, 0xFED8);
        m(0x643, 0xFED9, 0xFEDA, 0xFEDB, 0xFEDC); m(0x644, 0xFEDD, 0xFEDE, 0xFEDF, 0xFEE0);
        m(0x645, 0xFEE1, 0xFEE2, 0xFEE3, 0xFEE4); m(0x646, 0xFEE5, 0xFEE6, 0xFEE7, 0xFEE8);
        m(0x647, 0xFEE9, 0xFEEA, 0xFEEB, 0xFEEC); m(0x648, 0xFEED, 0xFEEE, 0, 0);
        m(0x649, 0xFEEF, 0xFEF0, 0, 0); m(0x64A, 0xFEF1, 0xFEF2, 0xFEF3, 0xFEF4);
        EXTRA.put(0x67E, new int[]{0xFB56, 0xFB57, 0xFB58, 0xFB59}); // peh
        EXTRA.put(0x686, new int[]{0xFB7A, 0xFB7B, 0xFB7C, 0xFB7D}); // tcheh
        EXTRA.put(0x698, new int[]{0xFB8A, 0xFB8B, 0, 0});           // jeh
        EXTRA.put(0x6A9, new int[]{0xFB8E, 0xFB8F, 0xFB90, 0xFB91}); // keheh
        EXTRA.put(0x6AF, new int[]{0xFB92, 0xFB93, 0xFB94, 0xFB95}); // gaf
        EXTRA.put(0x6CC, new int[]{0xFBFC, 0xFBFD, 0xFBFE, 0xFBFF}); // farsi yeh
    }

    private static int[] forms(int c) {
        if (c >= 0x621 && c < 0x64B) return MAIN[c - 0x621];
        return EXTRA.get(c);
    }

    private static boolean transparent(int c) { return (c >= 0x64B && c <= 0x65F) || c == 0x670 || c == 0x640; }

    /** Quick test: does the string contain anything that needs shaping / reordering? */
    public static boolean needs(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x0590) continue;
            if (c <= 0x08FF || (c >= 0xFB1D && c <= 0xFDFF) || (c >= 0xFE70 && c <= 0xFEFF)) return true;
        }
        return false;
    }

    public static boolean hasRtl(String s) { return needs(s); }

    /** True when the first strong character is right-to-left (the line should be right aligned / wiped right to left). */
    public static boolean isRtl(String s) {
        if (s == null) return false;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            byte d = Character.getDirectionality(cp);
            if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return true;
            if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return false;
        }
        return false;
    }

    /** Logical text in, visual (draw left-to-right) text out. */
    public static String visual(String s) {
        if (!needs(s)) return s == null ? "" : s;
        String shaped = shape(s);
        if (shaped.isEmpty()) return shaped;
        // Base direction = first strong character (so an English line with an Arabic word stays LTR).
        Bidi bidi = new Bidi(shaped, isRtl(shaped) ? Bidi.DIRECTION_RIGHT_TO_LEFT : Bidi.DIRECTION_LEFT_TO_RIGHT);
        if (bidi.isLeftToRight()) return shaped;
        int runs = bidi.getRunCount();
        byte[] levels = new byte[runs];
        String[] parts = new String[runs];
        for (int r = 0; r < runs; r++) {
            levels[r] = (byte) bidi.getRunLevel(r);
            String run = shaped.substring(bidi.getRunStart(r), bidi.getRunLimit(r));
            parts[r] = (levels[r] & 1) == 1 ? reverse(run) : run;
        }
        Bidi.reorderVisually(levels, 0, parts, 0, runs);
        StringBuilder sb = new StringBuilder(shaped.length());
        for (String p : parts) sb.append(p);
        return sb.toString();
    }

    /** Contextual shaping only (no reordering). Diacritics (harakat) are dropped: unifont draws them detached. */
    public static String shape(String s) {
        int n = s.length();
        StringBuilder out = new StringBuilder(n);
        int prev = 0; // previous non-transparent char, 0 = none
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (transparent(c)) continue;
            int[] f = forms(c);
            if (f == null) { out.append(c); prev = c; continue; }
            boolean prevDual = prev != 0 && isDual(prev);
            // lam + alef ligature
            if (c == 0x644 && i + 1 < n) {
                int j = i + 1;
                while (j < n && transparent(s.charAt(j))) j++;
                if (j < n) {
                    char a = s.charAt(j);
                    int iso = 0, fin = 0;
                    switch (a) {
                        case 0x622 -> { iso = 0xFEF5; fin = 0xFEF6; }
                        case 0x623 -> { iso = 0xFEF7; fin = 0xFEF8; }
                        case 0x625 -> { iso = 0xFEF9; fin = 0xFEFA; }
                        case 0x627 -> { iso = 0xFEFB; fin = 0xFEFC; }
                        default -> { }
                    }
                    if (iso != 0) {
                        out.append((char) (prevDual ? fin : iso));
                        prev = a; // alef never joins forward
                        i = j;
                        continue;
                    }
                }
            }
            int nextCh = 0;
            for (int j = i + 1; j < n; j++) {
                char x = s.charAt(j);
                if (transparent(x)) continue;
                nextCh = x;
                break;
            }
            boolean dual = f[2] != 0;
            boolean nextJoins = dual && nextCh != 0 && canJoinFromRight(nextCh);
            boolean prevJoins = prevDual && f[1] != 0;
            int g;
            if (prevJoins && nextJoins && f[3] != 0) g = f[3];
            else if (prevJoins) g = f[1];
            else if (nextJoins) g = f[2];
            else g = f[0];
            out.append((char) g);
            prev = c;
        }
        return out.toString();
    }

    private static boolean isDual(int c) { int[] f = forms(c); return f != null && f[2] != 0; }

    /** Can the character that follows connect to a letter on its right? (it has a final form) */
    private static boolean canJoinFromRight(int c) { int[] f = forms(c); return f != null && f[1] != 0; }

    private static String reverse(String run) {
        int[] cps = run.codePoints().toArray();
        StringBuilder sb = new StringBuilder(run.length());
        for (int i = cps.length - 1; i >= 0; i--) sb.appendCodePoint(mirror(cps[i]));
        return sb.toString();
    }

    private static int mirror(int cp) {
        return switch (cp) {
            case '(' -> ')'; case ')' -> '('; case '[' -> ']'; case ']' -> '['; case '{' -> '}'; case '}' -> '{';
            case '<' -> '>'; case '>' -> '<'; case 0xAB -> 0xBB; case 0xBB -> 0xAB;
            default -> cp;
        };
    }
}
