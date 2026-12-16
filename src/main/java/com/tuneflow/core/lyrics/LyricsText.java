package com.tuneflow.core.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** Line wrapping and font-id helpers (pure logic; widths come from the caller's measure function). */
public final class LyricsText {
    private LyricsText() {}

    /** Greedy word wrap, long words are split by code point, overflow ends in an ellipsis. Never returns an empty list. */
    public static List<String> wrap(String text, double maxPx, int maxLines, ToDoubleFunction<String> width) {
        List<String> out = new ArrayList<>();
        if (text == null) text = "";
        text = text.strip();
        if (text.isEmpty() || maxLines < 1) { out.add(""); return out; }
        if (maxPx < 20) maxPx = 20;
        if (width.applyAsDouble(text) <= maxPx) { out.add(text); return out; }
        StringBuilder cur = new StringBuilder();
        for (String word : text.split("\\s+")) {
            String trial = cur.length() == 0 ? word : cur + " " + word;
            if (width.applyAsDouble(trial) <= maxPx) { cur.setLength(0); cur.append(trial); continue; }
            if (cur.length() > 0) { out.add(cur.toString()); cur.setLength(0); }
            // the word alone may still be too long: split it
            String rest = word;
            while (width.applyAsDouble(rest) > maxPx && rest.codePointCount(0, rest.length()) > 1) {
                int n = rest.codePointCount(0, rest.length()), take = 1;
                while (take < n && width.applyAsDouble(rest.substring(0, rest.offsetByCodePoints(0, take + 1))) <= maxPx) take++;
                int cut = rest.offsetByCodePoints(0, take);
                out.add(rest.substring(0, cut));
                rest = rest.substring(cut);
            }
            cur.append(rest);
        }
        if (cur.length() > 0) out.add(cur.toString());
        if (out.size() > maxLines) {
            List<String> cut = new ArrayList<>(out.subList(0, maxLines));
            String last = cut.get(maxLines - 1);
            while (last.length() > 1 && width.applyAsDouble(last + "…") > maxPx) last = last.substring(0, last.offsetByCodePoints(last.length(), -1));
            cut.set(maxLines - 1, last + "…");
            return cut;
        }
        return out;
    }

    /** Shrink factor (<=1) so a single non-wrapping line fits maxPx. */
    public static float fit(double widthPx, double maxPx) { return widthPx <= maxPx || widthPx <= 0 ? 1f : (float) (maxPx / widthPx); }

    private static final java.util.regex.Pattern ID = java.util.regex.Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    public static boolean validFontId(String s) { return s != null && s.length() <= 80 && ID.matcher(s).matches(); }

    /** Resource id of the font. Bundled ones live in assets/tuneflow/font/*.json; vanilla ones always exist. */
    public static String fontId(LyricsConfig.FontFamily f, String custom) {
        return switch (f) {
            case DEFAULT -> "minecraft:default";
            case UNIFORM -> "minecraft:uniform";
            case ALT -> "minecraft:alt";
            case ILLAGER -> "minecraft:illageralt";
            case SANS -> "tuneflow:roboto";
            case ROUNDED -> "tuneflow:fredoka";
            case HAND -> "tuneflow:amatic";
            case CUSTOM -> validFontId(custom) ? custom : "minecraft:default";
        };
    }
}
