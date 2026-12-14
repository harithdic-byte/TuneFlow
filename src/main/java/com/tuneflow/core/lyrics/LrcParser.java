package com.tuneflow.core.lyrics;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses LRC (including multi-timestamp lines, [offset:] and enhanced word tags). */
public final class LrcParser {
    private LrcParser() {}

    private static final Pattern TIME = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET = Pattern.compile("^\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

    public static Lyrics parse(String lrc) {
        if (lrc == null || lrc.isBlank()) return Lyrics.EMPTY;
        List<Lyrics.Line> out = new ArrayList<>();
        long offset = 0;
        for (String raw : lrc.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            Matcher om = OFFSET.matcher(line);
            if (om.find()) { offset = Long.parseLong(om.group(1)); continue; }

            Matcher m = TIME.matcher(line);
            List<Long> stamps = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                stamps.add(toMs(m.group(1), m.group(2), m.group(3)));
                end = m.end();
            }
            if (stamps.isEmpty()) continue; // metadata such as [ti:], [ar:], or plain text
            String text = WORD_TAG.matcher(line.substring(end)).replaceAll("").strip();
            for (long t : stamps) out.add(new Lyrics.Line(Math.max(0, t - offset), text));
        }
        out.sort(Comparator.comparingLong(Lyrics.Line::timeMs));
        // Drop exact duplicates (same time + text).
        List<Lyrics.Line> dedup = new ArrayList<>(out.size());
        for (Lyrics.Line l : out) {
            if (!dedup.isEmpty()) {
                Lyrics.Line p = dedup.get(dedup.size() - 1);
                if (p.timeMs() == l.timeMs() && p.text().equals(l.text())) continue;
            }
            dedup.add(l);
        }
        return new Lyrics(dedup);
    }

    /** Plain (un-timed) lyrics: one entry per non-empty line, any [mm:ss] tags and LRC metadata removed. */
    public static List<String> parsePlain(String text) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String raw : text.split("\\R")) {
            String line = WORD_TAG.matcher(TIME.matcher(raw).replaceAll("")).replaceAll("").strip();
            if (line.isEmpty()) continue;
            if (line.matches("^\\[[a-zA-Z]+:.*]$")) continue; // [ar:..] [ti:..]
            out.add(line);
        }
        return out;
    }

    private static long toMs(String min, String sec, String frac) {
        long ms = Long.parseLong(min) * 60_000L + Long.parseLong(sec) * 1000L;
        if (frac != null && !frac.isEmpty()) {
            String f = (frac + "00").substring(0, 3); // ".5" -> 500, ".50" -> 500, ".500" -> 500
            ms += Long.parseLong(f);
        }
        return ms;
    }
}
