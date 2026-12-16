package com.tuneflow.client.render3d;

import com.tuneflow.core.color.Argb;
import com.tuneflow.core.lyrics.LyricsConfig;
import com.tuneflow.core.lyrics.LyricsText;
import com.tuneflow.core.text.BidiText;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import net.minecraft.text.StyleSpriteSource;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Text preparation shared by the in-world renderer and the settings preview: Arabic shaping + bidi reordering, wrapping,
 * font / bold / italic styles, per-character colours (gradient, karaoke) and letter / word spacing. Results are cached
 * (bounded) so nothing is rebuilt per frame unless the text or the style settings changed.
 */
public final class LyricsGlyphs {
    private LyricsGlyphs() {}

    public static final int LINE_H = 11;       // text px between wrapped sublines

    public static final class Sub {
        public String visual;
        public int[] cps;
        public Style[] lit, dim;
        public OrderedText allLit, allDim;
        public OrderedText[] gLit, gDim;     // only in spaced mode
        public float[] xs;                   // glyph x (spaced mode)
        public float w;
        public boolean rtl, spaced;
        public Style baseStyle;
        private final Map<Integer, OrderedText> solid = new HashMap<>();
        private final Map<Integer, OrderedText[]> solidG = new HashMap<>();

        /** The whole subline in a single colour (extrusion / glow layers). */
        public OrderedText solid(int rgb) {
            return solid.computeIfAbsent(rgb & 0xFFFFFF, k -> ordered(visual, baseStyle.withColor(k)));
        }
        public OrderedText glyph(int rgb, int i) {
            OrderedText[] a = solidG.computeIfAbsent(rgb & 0xFFFFFF, k -> {
                OrderedText[] r = new OrderedText[cps.length];
                for (int n = 0; n < r.length; n++) r[n] = OrderedText.styled(cps[n], baseStyle.withColor(k));
                return r;
            });
            return a[i];
        }
    }

    public static final class Prep {
        public final List<Sub> subs = new ArrayList<>();
        public int total;
        public float widest;
        public float height() { return subs.size() * LINE_H; }
    }

    private static final Map<String, Prep> CACHE = new HashMap<>();
    private static final Map<String, Boolean> FONT_OK = new HashMap<>();

    public static float alignX(LyricsConfig c, String text, float w, float widest) {
        LyricsConfig.Align a = BidiText.isRtl(text) ? c.alignArabic : c.alignEnglish;
        return switch (a) { case LEFT -> -widest / 2f; case RIGHT -> widest / 2f - w; default -> -w / 2f; };
    }

    public static void clear() { CACHE.clear(); FONT_OK.clear(); }

    static boolean fontExists(String id) {
        if (id.startsWith("minecraft:")) return true;
        return FONT_OK.computeIfAbsent(id, k -> {
            try {
                Identifier i = Identifier.of(k);
                return MinecraftClient.getInstance().getResourceManager().getResource(Identifier.of(i.getNamespace(), "font/" + i.getPath() + ".json")).isPresent();
            } catch (RuntimeException e) { return false; }
        });
    }

    public static String fontId(LyricsConfig c, boolean current) {
        String id = LyricsText.fontId(current ? c.fontCurrent : c.fontSecondary, c.fontCustom);
        return fontExists(id) ? id : "minecraft:default";
    }

    static Style base(String fontId, boolean bold, boolean italic) {
        Style s = Style.EMPTY.withFont(new StyleSpriteSource.Font(Identifier.of(fontId)));
        if (bold) s = s.withBold(Boolean.TRUE);
        if (italic) s = s.withItalic(Boolean.TRUE);
        return s;
    }

    private static OrderedText ordered(String visual, Style st) {
        return v -> {
            for (int i = 0, idx = 0; i < visual.length(); ) {
                int cp = visual.codePointAt(i);
                if (!v.accept(idx++, st, cp)) return false;
                i += Character.charCount(cp);
            }
            return true;
        };
    }

    private static String shown(String s) { return BidiText.needs(s) ? BidiText.visual(s) : s; }

    /** @param current  true for the line being sung (main font / size rules), false for secondary lines */
    public static Prep prepare(String text, LyricsConfig c, boolean current, int color) {
        boolean bold = current ? c.boldCurrent : c.boldSecondary;
        boolean italic = current ? c.italicCurrent : c.italicSecondary;
        String fid = fontId(c, current);
        boolean grad = c.gradientText && current;
        String key = text + '\u0001' + fid + bold + italic + current + c.letterSpacing + c.wordSpacing + grad + (grad ? c.gradientColor : 0) + color
            + c.maxLinePx + (current ? c.currentColor : 0) + c.neon + c.cinematicHighlight;
        Prep p = CACHE.get(key);
        if (p != null) return p;
        if (CACHE.size() > 64) CACHE.clear();

        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        Style st = base(fid, bold, italic);
        float ls = c.letterSpacing, ws = c.wordSpacing;
        java.util.function.ToDoubleFunction<String> measure = s -> {
            String v = shown(s);
            int n = v.codePointCount(0, v.length());
            return font.getWidth(ordered(v, st)) + Math.max(0, n - 1) * (BidiText.isRtl(s) ? 0 : ls) + countSpaces(v) * ws;
        };
        List<String> lines = LyricsText.wrap(text, c.maxLinePx, current ? 3 : 1, measure);
        p = new Prep();
        int rgb = color & 0xFFFFFF;
        int dimRgb = Argb.lerp(color | 0xFF000000, 0xFF8A97A6, 0.45f) & 0xFFFFFF;
        for (String ln : lines) {
            Sub s = new Sub();
            s.visual = shown(ln);
            s.rtl = BidiText.isRtl(ln);
            s.cps = s.visual.codePoints().toArray();
            s.baseStyle = st;
            int n = s.cps.length;
            s.lit = new Style[n]; s.dim = new Style[n];
            for (int i = 0; i < n; i++) {
                int col = grad && n > 1 ? Argb.lerp(color | 0xFF000000, c.gradientColor | 0xFF000000, i / (float) (n - 1)) & 0xFFFFFF : rgb;
                s.lit[i] = st.withColor(col);
                s.dim[i] = st.withColor(grad && n > 1 ? Argb.lerp(col | 0xFF000000, 0xFF8A97A6, 0.45f) & 0xFFFFFF : dimRgb);
            }
            s.spaced = !s.rtl && (ls > 0.01f || ws > 0.01f);
            if (s.spaced) {
                s.xs = new float[n]; s.gLit = new OrderedText[n]; s.gDim = new OrderedText[n];
                float x = 0;
                for (int i = 0; i < n; i++) {
                    s.xs[i] = x;
                    s.gLit[i] = OrderedText.styled(s.cps[i], s.lit[i]);
                    s.gDim[i] = OrderedText.styled(s.cps[i], s.dim[i]);
                    x += font.getWidth(s.gLit[i]) + ls + (s.cps[i] == ' ' ? ws : 0);
                }
                s.w = Math.max(0, x - ls);
            } else {
                s.allLit = whole(s, true, 0, false); s.allDim = whole(s, false, 0, false);
                s.w = font.getWidth(s.allLit);
            }
            p.subs.add(s); p.total += n; p.widest = Math.max(p.widest, s.w);
        }
        CACHE.put(key, p);
        return p;
    }

    private static int countSpaces(String s) { int n = 0; for (int i = 0; i < s.length(); i++) if (s.charAt(i) == ' ') n++; return n; }

    private static OrderedText whole(Sub s, boolean lit, int litCount, boolean mixed) {
        final Style[] a = s.lit, b = s.dim; final int[] cps = s.cps; final int n = cps.length; final boolean rtl = s.rtl;
        if (!mixed) { final Style[] use = lit ? a : b; return v -> { for (int i = 0; i < n; i++) if (!v.accept(i, use[i], cps[i])) return false; return true; }; }
        return v -> {
            for (int i = 0; i < n; i++) {
                boolean on = rtl ? i >= n - litCount : i < litCount;
                if (!v.accept(i, on ? a[i] : b[i], cps[i])) return false;
            }
            return true;
        };
    }

    /** Text of a subline with the first `litCount` characters (from the right for RTL) lit. */
    public static OrderedText karaoke(Sub s, int litCount) {
        if (litCount <= 0) return s.allDim;
        if (litCount >= s.cps.length) return s.allLit;
        return whole(s, true, litCount, true);
    }
}
