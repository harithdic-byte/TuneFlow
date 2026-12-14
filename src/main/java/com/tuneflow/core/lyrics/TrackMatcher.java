package com.tuneflow.core.lyrics;

import java.text.Normalizer;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Decides whether a lyrics-provider record is the SAME recording as the track that is playing.
 * It is deliberately strict: a wrong song's lyrics are worse than none. Title must match after
 * normalisation, an artist must overlap, and synced timing is only trusted when durations agree.
 */
public final class TrackMatcher {
    private TrackMatcher() {}

    /** Max duration difference (seconds) for which synced timestamps are trusted. */
    public static final double SYNC_TOLERANCE_SEC = 3.5;

    public enum Verdict { REJECT, TEXT_ONLY, SYNC_OK }

    public record Match(Verdict verdict, double score) {}

    public static Match match(String title, String artist, String album, long durSec,
                              String cTitle, String cArtist, String cAlbum, double cDurSec) {
        String t = normTitle(title), ct = normTitle(cTitle);
        if (t.isEmpty() || ct.isEmpty() || !t.equals(ct)) return new Match(Verdict.REJECT, 0);
        boolean durKnown = durSec > 0 && cDurSec > 0;
        double diff = durKnown ? Math.abs(durSec - cDurSec) : 0;
        boolean artistKnown = artist != null && !artist.isBlank();
        double score = 10;
        if (artistKnown) {
            if (!artistsOverlap(artist, cArtist)) return new Match(Verdict.REJECT, 0);
            score += 5;
        } else {
            // No artist reported: only accept when the duration agrees almost exactly.
            if (!durKnown || diff > 1.0) return new Match(Verdict.REJECT, 0);
        }
        if (album != null && !album.isBlank() && cAlbum != null && normTitle(album).equals(normTitle(cAlbum))) score += 2;
        if (durKnown) score += Math.max(0, 3 - diff);
        Verdict v = (!durKnown || diff <= SYNC_TOLERANCE_SEC) ? Verdict.SYNC_OK : Verdict.TEXT_ONLY;
        return new Match(v, score);
    }

    // ------------------------------------------------------------------ normalisation

    /** lower-case, no accents / Arabic marks, no "(feat. x)", "- remastered 2011", punctuation or spaces runs. */
    public static String normTitle(String s) {
        if (s == null) return "";
        String x = s.toLowerCase(Locale.ROOT);
        x = x.replaceAll("[\\(\\[][^\\)\\]]*(feat|ft\\.|with|remaster|remastered|mono|stereo|deluxe|bonus|explicit|clean)[^\\)\\]]*[\\)\\]]", " ");
        x = x.replaceAll("\\s[-\u2013\u2014]\\s*(feat\\.?|ft\\.?|with)\\b.*$", " ");
        x = x.replaceAll("\\s[-\u2013\u2014]\\s*(\\d{4}\\s*)?(remaster(ed)?|mono|stereo|single version|album version)\\b.*$", " ");
        return fold(x);
    }

    public static String normArtist(String s) { return s == null ? "" : fold(s.toLowerCase(Locale.ROOT)); }

    private static String fold(String x) {
        x = Normalizer.normalize(x, Normalizer.Form.NFKD);
        StringBuilder sb = new StringBuilder(x.length());
        for (int i = 0; i < x.length(); i++) {
            char c = x.charAt(i);
            int ty = Character.getType(c);
            if (ty == Character.NON_SPACING_MARK || c == 0x640) continue; // accents, harakat, tatweel
            switch (c) {
                case 0x623, 0x625, 0x622, 0x671 -> c = 0x627;   // alef variants -> alef
                case 0x649 -> c = 0x64A;                        // alef maqsura -> yeh
                case 0x6CC -> c = 0x64A;                        // farsi yeh
                case 0x629 -> c = 0x647;                        // teh marbuta -> heh
                case 0x6A9 -> c = 0x643;                        // keheh -> kaf
                default -> { }
            }
            if (Character.isLetterOrDigit(c)) sb.append(c);
        }
        return sb.toString();
    }

    private static Set<String> artistTokens(String a) {
        Set<String> out = new HashSet<>();
        if (a == null) return out;
        String lower = a.toLowerCase(Locale.ROOT);
        for (String p : lower.split("\\s*(,|;|&|/|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bx\\b|\\band\\b|\u060C|\u061B)\\s*")) {
            String n = fold(p);
            if (!n.isEmpty()) out.add(n);
        }
        String whole = fold(lower);
        if (!whole.isEmpty()) out.add(whole);
        return out;
    }

    static boolean artistsOverlap(String a, String b) {
        Set<String> x = artistTokens(a), y = artistTokens(b);
        if (x.isEmpty() || y.isEmpty()) return false;
        for (String s : x) if (y.contains(s)) return true;
        return false;
    }
}
