package com.tuneflow.core.color;

import java.util.ArrayList;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Original procedural "cover" generator: used when no real album art is available.
 * Deterministic per seed, so the same song always gets the same artwork.
 */
public final class CoverGen {
    private CoverGen() {}

    /** A horizontal run of one colour, in cover-grid cells. */
    public record Run(int x, int y, int w, int color) {}

    public static int[] generate(String seed, int n) {
        long h = fnv1a(seed == null ? "" : seed);
        SplittableRandom rnd = new SplittableRandom(h);
        float hue1 = rnd.nextFloat();
        float hue2 = hue1 + 0.07f + rnd.nextFloat() * 0.16f;
        float ang = rnd.nextFloat() * (float) (Math.PI * 2);
        float dx = (float) Math.cos(ang), dy = (float) Math.sin(ang);
        int c1 = Argb.fromHsv(hue1, 0.65f + rnd.nextFloat() * 0.25f, 0.55f + rnd.nextFloat() * 0.2f);
        int c2 = Argb.fromHsv(hue2, 0.70f + rnd.nextFloat() * 0.25f, 0.85f + rnd.nextFloat() * 0.15f);

        int blobs = 2;
        float[] bx = new float[blobs], by = new float[blobs], br = new float[blobs];
        int[] bc = new int[blobs];
        for (int i = 0; i < blobs; i++) {
            bx[i] = 0.15f + rnd.nextFloat() * 0.7f;
            by[i] = 0.15f + rnd.nextFloat() * 0.7f;
            br[i] = 0.25f + rnd.nextFloat() * 0.3f;
            bc[i] = Argb.fromHsv(hue1 + 0.3f + rnd.nextFloat() * 0.4f, 0.55f + rnd.nextFloat() * 0.3f, 0.95f);
        }
        int[] out = new int[n * n];
        for (int y = 0; y < n; y++) {
            for (int x = 0; x < n; x++) {
                float u = (x + 0.5f) / n, v = (y + 0.5f) / n;
                float t = (u - 0.5f) * dx + (v - 0.5f) * dy + 0.5f;
                int col = Argb.lerp(c1, c2, Math.max(0f, Math.min(1f, t)));
                for (int i = 0; i < blobs; i++) {
                    float d = (float) Math.hypot(u - bx[i], v - by[i]);
                    float w = 1f - Math.min(1f, d / br[i]);
                    w = w * w * (3f - 2f * w) * 0.6f;
                    if (w > 0f) col = Argb.lerp(col, bc[i], w);
                }
                float vd = (float) Math.hypot(u - 0.5f, v - 0.5f);
                col = Argb.mulRgb(col, 1f - 0.28f * vd * vd * 2f);
                out[y * n + x] = Argb.opaque(col);
            }
        }
        return out;
    }

    /** Merges equal neighbours on each row so the renderer issues fewer fill calls. */
    public static List<Run> runs(int[] px, int n) {
        List<Run> list = new ArrayList<>();
        for (int y = 0; y < n; y++) {
            int x = 0;
            while (x < n) {
                int c = px[y * n + x];
                int e = x + 1;
                while (e < n && px[y * n + e] == c) e++;
                list.add(new Run(x, y, e - x, c));
                x = e;
            }
        }
        return list;
    }

    /** Box-filter downsample of a square-ish ARGB image to n*n. */
    public static int[] downsample(int[] src, int sw, int sh, int n) {
        int[] out = new int[n * n];
        for (int y = 0; y < n; y++) {
            int y0 = y * sh / n, y1 = Math.max(y0 + 1, (y + 1) * sh / n);
            for (int x = 0; x < n; x++) {
                int x0 = x * sw / n, x1 = Math.max(x0 + 1, (x + 1) * sw / n);
                long a = 0, r = 0, g = 0, b = 0;
                int cnt = 0;
                for (int yy = y0; yy < y1 && yy < sh; yy++) {
                    for (int xx = x0; xx < x1 && xx < sw; xx++) {
                        int c = src[yy * sw + xx];
                        a += Argb.a(c); r += Argb.r(c); g += Argb.g(c); b += Argb.b(c);
                        cnt++;
                    }
                }
                out[y * n + x] = cnt == 0 ? 0xFF000000
                    : Argb.of((int) (a / cnt), (int) (r / cnt), (int) (g / cnt), (int) (b / cnt));
            }
        }
        return out;
    }

    static long fnv1a(String s) {
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < s.length(); i++) { h ^= s.charAt(i); h *= 0x100000001b3L; }
        return h;
    }
}
