package com.tuneflow.core.lyrics;

import java.util.List;

/** Time-synced lyrics (immutable). */
public final class Lyrics {
    public record Line(long timeMs, String text) {}

    public static final Lyrics EMPTY = new Lyrics(List.of());

    private final List<Line> lines;

    public Lyrics(List<Line> lines) { this.lines = List.copyOf(lines); }

    public boolean isEmpty() { return lines.isEmpty(); }
    public int size() { return lines.size(); }
    public Line get(int i) { return lines.get(i); }

    /** Index of the line active at posMs, or -1 before the first line. */
    public int indexAt(long posMs) {
        int lo = 0, hi = lines.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).timeMs() <= posMs) { ans = mid; lo = mid + 1; } else { hi = mid - 1; }
        }
        return ans;
    }

    /** Text of line i, or "" when out of range. */
    public String textAt(int i) { return i >= 0 && i < lines.size() ? lines.get(i).text() : ""; }

    /**
     * Karaoke progress (0..1) through line idx. The wipe takes roughly as long as the line would be
     * sung (~85 ms per character), capped by the gap to the next line so it always completes.
     */
    public float progress(int idx, long posMs) {
        if (idx < 0 || idx >= lines.size()) return 0f;
        Line cur = lines.get(idx);
        if (cur.text().isEmpty()) return 0f;
        long gap = idx + 1 < lines.size() ? lines.get(idx + 1).timeMs() - cur.timeMs() : 6000;
        double sing = Math.max(900, cur.text().length() * 85.0);
        double dur = Math.max(300, Math.min(sing, gap * 0.92));
        double p = (posMs - cur.timeMs()) / dur;
        return (float) Math.max(0, Math.min(1, p));
    }
}
