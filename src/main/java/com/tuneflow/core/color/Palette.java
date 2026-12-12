package com.tuneflow.core.color;

/** Accent colours derived from cover art. */
public record Palette(int accent, int secondary, int dominant) {

    public static final Palette DEFAULT = new Palette(0xFF9B7BFF, 0xFF27D9E8, 0xFF1A2230);

    /** Picks a vibrant accent + a hue-shifted secondary from ARGB pixels (4-bit/channel histogram). */
    public static Palette fromPixels(int[] px) {
        if (px == null || px.length == 0) return DEFAULT;
        int[] count = new int[4096];
        long[] sr = new long[4096], sg = new long[4096], sb = new long[4096];
        int used = 0;
        for (int c : px) {
            if (Argb.a(c) < 128) continue;
            int key = ((Argb.r(c) >> 4) << 8) | ((Argb.g(c) >> 4) << 4) | (Argb.b(c) >> 4);
            count[key]++;
            sr[key] += Argb.r(c); sg[key] += Argb.g(c); sb[key] += Argb.b(c);
            used++;
        }
        if (used == 0) return DEFAULT;

        int domKey = -1, accKey = -1;
        double domBest = -1, accBest = 0;
        for (int k = 0; k < 4096; k++) {
            if (count[k] == 0) continue;
            int avg = avgColor(count[k], sr[k], sg[k], sb[k], k);
            float[] hsv = Argb.toHsv(avg);
            if (count[k] > domBest) { domBest = count[k]; domKey = k; }
            if (hsv[1] < 0.28f || hsv[2] < 0.30f) continue;       // too grey / too dark to be an accent
            double score = count[k] * Math.pow(0.25 + hsv[1], 2) * (0.4 + hsv[2]);
            if (score > accBest) { accBest = score; accKey = k; }
        }
        int dominant = avgColor(count[domKey], sr[domKey], sg[domKey], sb[domKey], domKey);
        int accent = accKey >= 0
            ? avgColor(count[accKey], sr[accKey], sg[accKey], sb[accKey], accKey)
            : dominant;
        accent = Argb.vibrant(accent, 0.45f, 0.78f);

        // Secondary: strongest vibrant bucket with a clearly different hue, else a rotated accent.
        float accHue = Argb.toHsv(accent)[0];
        int secKey = -1;
        double secBest = 0;
        for (int k = 0; k < 4096; k++) {
            if (count[k] == 0) continue;
            int avg = avgColor(count[k], sr[k], sg[k], sb[k], k);
            float[] hsv = Argb.toHsv(avg);
            if (hsv[1] < 0.28f || hsv[2] < 0.30f) continue;
            float dh = Math.abs(hsv[0] - accHue);
            dh = Math.min(dh, 1f - dh);
            if (dh < 0.08f) continue;
            double score = count[k] * Math.pow(0.25 + hsv[1], 2) * (0.4 + hsv[2]);
            if (score > secBest) { secBest = score; secKey = k; }
        }
        int secondary = secKey >= 0
            ? Argb.vibrant(avgColor(count[secKey], sr[secKey], sg[secKey], sb[secKey], secKey), 0.45f, 0.78f)
            : Argb.fromHsv(accHue + 0.12f, Math.max(0.5f, Argb.toHsv(accent)[1]), Math.max(0.85f, Argb.toHsv(accent)[2]));
        return new Palette(accent, secondary, Argb.opaque(dominant));
    }

    private static int avgColor(int n, long r, long g, long b, int keyFallback) {
        if (n <= 0) return 0xFF000000 | ((keyFallback >> 8) * 17) << 16 | (((keyFallback >> 4) & 15) * 17) << 8 | ((keyFallback & 15) * 17);
        return Argb.of(255, (int) (r / n), (int) (g / n), (int) (b / n));
    }
}
