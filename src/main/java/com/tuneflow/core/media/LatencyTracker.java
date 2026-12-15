package com.tuneflow.core.media;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Rolling latency statistics per pipeline stage (last 128 samples each): mean, p95, max, last. */
public final class LatencyTracker {
    public record Stats(String name, int count, double mean, long p95, long max, long last) {
        public String line() { return name + ": n=" + count + " mean=" + Math.round(mean) + " ms p95=" + p95 + " ms max=" + max + " ms last=" + last + " ms"; }
    }

    private static final int CAP = 128;
    private final Map<String, long[]> ring = new LinkedHashMap<>();
    private final Map<String, Integer> total = new LinkedHashMap<>();

    public synchronized void record(String metric, long ms) {
        if (ms < 0) ms = 0;
        if (ms > 600_000) return;   // clock jump / garbage: not a latency
        long[] r = ring.computeIfAbsent(metric, k -> new long[CAP]);
        int n = total.merge(metric, 1, Integer::sum);
        r[(n - 1) % CAP] = ms;
    }

    public synchronized Stats stats(String metric) {
        long[] r = ring.get(metric);
        int n = total.getOrDefault(metric, 0);
        if (r == null || n == 0) return new Stats(metric, 0, 0, 0, 0, 0);
        int cnt = Math.min(n, CAP);
        long[] v = Arrays.copyOf(r, cnt);
        if (n > CAP) v = r.clone();
        long last = r[(n - 1) % CAP];
        Arrays.sort(v);
        double sum = 0;
        for (long x : v) sum += x;
        long p95 = v[Math.min(cnt - 1, (int) Math.ceil(cnt * 0.95) - 1)];
        return new Stats(metric, cnt, sum / cnt, p95, v[cnt - 1], last);
    }

    public synchronized List<Stats> all() {
        List<Stats> l = new ArrayList<>();
        for (String k : new ArrayList<>(ring.keySet())) l.add(stats(k));
        return l;
    }
}
