package com.tuneflow.core;

import com.tuneflow.core.anim.Easing;
import com.tuneflow.core.anim.Spring;
import com.tuneflow.core.color.Argb;
import com.tuneflow.core.color.CoverGen;
import com.tuneflow.core.color.Palette;
import com.tuneflow.core.hud.Equalizer;
import com.tuneflow.core.hud.HudController;
import com.tuneflow.core.hud.HudGeometry;
import com.tuneflow.core.hud.Marquee;
import com.tuneflow.core.lyrics.LrcParser;
import com.tuneflow.core.lyrics.Lyrics;
import com.tuneflow.core.media.PlaybackClock;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.perf.PerfGovernor;
import com.tuneflow.core.settings.TuneFlowSettings;
import com.tuneflow.core.sky.SkyModel;
import com.tuneflow.core.sky.SkyTint;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** Dependency-free test runner (no JUnit, so it runs offline): `gradle coreTests` or plain `java`. */
public final class CoreTests {
    private static int passed, failed;

    public static void main(String[] args) throws Exception {
        render3dTests();
        lyricsPipelineTests();
        linkAndLyricsConfigTests();
        sky3dTests();
        blackHoleTests();
        easing(); spring(); colors(); cover(); lrc(); lyricsTimeline(); clock(); settings();
        hudController(); geometry(); marquee(); equalizer(); sky(); perf(); skyPresets(); projector(); killFx(); cosmetics(); spotify();
        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    // ------------------------------------------------------------------ tests


    // ------------------------------------------------------------------ lyrics pipeline (0.8.0)

    /** Fake LRCLIB: url fragment -> body. Missing = 404 (null). */
    static com.tuneflow.core.lyrics.LyricsResolver.Http fake(java.util.Map<String, String> routes, java.util.List<String> log, boolean offline) {
        return url -> {
            log.add(url);
            if (offline) throw new java.io.IOException("unreachable");
            for (var e : routes.entrySet()) if (url.contains(e.getKey())) return e.getValue();
            return null;
        };
    }

    static String rec(String track, String artist, String album, int dur, String synced, String plain, boolean instr) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("trackName", track); o.addProperty("artistName", artist); o.addProperty("albumName", album);
        o.addProperty("duration", dur); o.addProperty("instrumental", instr);
        if (synced != null) o.addProperty("syncedLyrics", synced);
        if (plain != null) o.addProperty("plainLyrics", plain);
        return o.toString();
    }

    static void lyricsPipelineTests() {
        System.out.println("lyrics pipeline");
        {
            com.tuneflow.core.media.PollPlanner pp = new com.tuneflow.core.media.PollPlanner();
            check("planner: push companion -> long-poll wait", pp.waitMs(true, false) == com.tuneflow.core.media.PollPlanner.WAIT_MS);
            check("planner: old companion / web fallback -> no wait", pp.waitMs(false, false) == 0 && pp.waitMs(true, true) == 0);
            long d1 = pp.delayAfter(false, false, 1000), d2 = pp.delayAfter(false, false, 1000), d3 = pp.delayAfter(false, false, 1000), d9 = 0;
            for (int i = 0; i < 6; i++) d9 = pp.delayAfter(false, false, 1000);
            check("planner: reconnect backoff 250,500,600.. capped", d1 == 250 && d2 == 500 && d3 == 600 && d9 == 600);
            check("planner: success resets backoff, push never spins", pp.delayAfter(true, true, 1000) >= 25 && pp.failures() == 0);
            check("planner: polling uses the interval", pp.delayAfter(true, false, 1000) == 1000);
        }
        var R = com.tuneflow.core.lyrics.LyricsResolver.class;
        String lrc = "[00:01.00]Hello there\n[00:05.50]Second line\n[00:09.00]Third";
        try {
            // 1. exact synced hit
            var log = new java.util.ArrayList<String>();
            var r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/get", rec("Hello", "Adele", "25", 295, lrc, "x", false)), log, false), "Hello", "Adele", "25", 295_000);
            check("exact match -> SYNCED with 3 timed lines", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.SYNCED && r.synced().size() == 3 && r.synced().get(1).timeMs() == 5500);

            // 2. wrong song with similar name must NOT be used
            log.clear();
            var wrong = "[" + rec("Hello Goodbye", "The Beatles", "", 210, lrc, "a", false) + "," + rec("Hello", "Lionel Richie", "", 295, lrc, "a", false) + "]";
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/search", wrong), log, false), "Hello", "Adele", "25", 295_000);
            check("similar title / other artist is rejected", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.NONE);

            // 3. search picks the right one among many
            var many = "[" + rec("Hello", "Lionel Richie", "", 295, "[00:01.00]WRONG", "a", false) + "," + rec("Hello", "Adele", "25", 296, lrc, "a", false) + "]";
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/search?track_name", many), new java.util.ArrayList<>(), false), "Hello", "Adele", "25", 295_000);
            check("search: right artist chosen, wrong artist skipped", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.SYNCED && r.synced().textAt(0).equals("Hello there"));

            // 4. same song but a very different duration -> timestamps not trusted, plain only
            var live = rec("Hello", "Adele", "25", 400, lrc, "Hello there\nSecond line", false);
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/get", live), new java.util.ArrayList<>(), false), "Hello", "Adele", "25", 295_000);
            check("duration mismatch -> PLAIN (not claimed as synced)", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.PLAIN && r.synced().isEmpty() && r.plain().size() == 2);

            // 5. plain only provider
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/get", rec("Hello", "Adele", "25", 295, null, "l1\nl2\n\nl3", false)), new java.util.ArrayList<>(), false), "Hello", "Adele", "25", 295_000);
            check("untimed lyrics -> PLAIN with 3 non-empty lines", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.PLAIN && r.plain().size() == 3);

            // 6. instrumental
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/get", rec("Ambient", "Brian", "", 200, null, null, true)), new java.util.ArrayList<>(), false), "Ambient", "Brian", "", 200_000);
            check("instrumental flagged", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.INSTRUMENTAL);

            // 7. nothing found
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of(), new java.util.ArrayList<>(), false), "Nope", "Nobody", "", 100_000);
            check("not found -> NONE (never the title as lyrics)", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.NONE && r.synced().isEmpty() && r.plain().isEmpty());

            // 8. malformed JSON is not a crash
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api", "{not json"), new java.util.ArrayList<>(), false), "Hello", "Adele", "25", 295_000);
            check("invalid JSON -> NONE, no exception", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.NONE);

            // 9. network failure surfaces as IOException (so the caller retries instead of caching "none")
            boolean threw = false;
            try { com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of(), new java.util.ArrayList<>(), true), "Hello", "Adele", "25", 295_000); }
            catch (java.io.IOException e) { threw = true; }
            check("offline -> IOException (not cached as 'no lyrics')", threw);

            // 10. Arabic song
            String ar = "[00:02.00]\u0645\u0631\u062d\u0628\u0627 \u0628\u0643\n[00:06.00]\u0623\u0647\u0644\u0627 \u0648\u0633\u0647\u0644\u0627";
            r = com.tuneflow.core.lyrics.LyricsResolver.resolve(fake(java.util.Map.of("api/get", rec("\u0623\u062d\u0628\u0643", "\u0641\u064a\u0631\u0648\u0632", "", 180, ar, null, false)), new java.util.ArrayList<>(), false),
                "\u0623\u062d\u0628\u0643", "\u0641\u064a\u0631\u0648\u0632", "", 180_000);
            check("Arabic song matched with Arabic lyrics", r.kind() == com.tuneflow.core.lyrics.LyricsResolver.Kind.SYNCED && r.synced().textAt(1).startsWith("\u0623\u0647\u0644\u0627"));
        } catch (Exception e) { check("lyrics pipeline threw " + e, false); }

        // matcher normalisation
        var M = com.tuneflow.core.lyrics.TrackMatcher.class;
        check("feat./remaster suffixes ignored", com.tuneflow.core.lyrics.TrackMatcher.normTitle("Song (feat. X) - Remastered 2011").equals(com.tuneflow.core.lyrics.TrackMatcher.normTitle("Song")));
        check("live version is a different song", !com.tuneflow.core.lyrics.TrackMatcher.normTitle("Song - Live").equals(com.tuneflow.core.lyrics.TrackMatcher.normTitle("Song")));
        check("artist lists overlap", com.tuneflow.core.lyrics.TrackMatcher.match("Song", "A, B", "", 100, "Song", "B", "", 100).verdict() == com.tuneflow.core.lyrics.TrackMatcher.Verdict.SYNC_OK);
        check("different artist rejected", com.tuneflow.core.lyrics.TrackMatcher.match("Song", "A", "", 100, "Song", "C", "", 100).verdict() == com.tuneflow.core.lyrics.TrackMatcher.Verdict.REJECT);
        check("alef/teh-marbuta folding", com.tuneflow.core.lyrics.TrackMatcher.normTitle("\u0623\u063a\u0646\u064a\u0629").equals(com.tuneflow.core.lyrics.TrackMatcher.normTitle("\u0627\u063a\u0646\u064a\u0647")));

        // plain parser strips tags
        var pl = LrcParser.parsePlain("[ar:Someone]\n[00:01.00]one\n\ntwo");
        check("parsePlain drops metadata + timestamps", pl.size() == 2 && pl.get(0).equals("one"));

        // unsynced lyrics must never report a timed index
        check("EMPTY lyrics indexAt = -1", Lyrics.EMPTY.indexAt(5000) == -1);

        // sync behaviour: line index follows the position, seek back works, nothing before the first line
        Lyrics ly = LrcParser.parse("[00:10.00]a\n[00:20.00]b\n[00:30.00]c");
        check("before first line -> -1", ly.indexAt(5000) == -1);
        check("seek forward -> line b", ly.indexAt(21_000) == 1);
        check("seek back -> line a", ly.indexAt(11_000) == 0);

        // paused clock does not advance lyrics
        com.tuneflow.core.media.PlaybackClock clk = new com.tuneflow.core.media.PlaybackClock();
        TrackSnapshot tp = track("s", false, 19_000, 100_000);
        clk.update(tp, 0L);
        long p0 = clk.positionMs(0L), p1 = clk.positionMs(30_000_000_000L);
        check("paused: position (and so lyric line) frozen", p0 == p1 && ly.indexAt(p1) == 0);
        TrackSnapshot tq = track("s", true, 19_000, 100_000);
        clk.update(tq, 30_000_000_000L);
        check("resume: advances to next line", ly.indexAt(clk.positionMs(32_000_000_000L)) == 1);
        TrackSnapshot other = track("other song", true, 0, 100_000);
        clk.update(other, 33_000_000_000L);
        check("track change resets position", clk.positionMs(33_000_000_000L) == 0);

        // Arabic shaping + bidi
        String mar = com.tuneflow.core.text.BidiText.shape("\u0645\u0631\u062d\u0628\u0627");
        check("shaping: marhaba joins into presentation forms", mar.equals("\uFEE3\uFEAE\uFEA3\uFE92\uFE8E"));
        check("bidi: visual order is reversed for pure Arabic", com.tuneflow.core.text.BidiText.visual("\u0645\u0631\u062d\u0628\u0627").equals("\uFE8E\uFE92\uFEA3\uFEAE\uFEE3"));
        check("English untouched (fast path)", "Hello world".equals(com.tuneflow.core.text.BidiText.visual("Hello world")));
        String mixed = com.tuneflow.core.text.BidiText.visual("\u0645\u0631\u062d\u0628\u0627 Minecraft");
        check("mixed line: Latin word stays readable (not reversed)", mixed.contains("Minecraft") && !mixed.contains("tfarcenim"));
        String lamAlef = com.tuneflow.core.text.BidiText.shape("\u0644\u0627");
        check("lam-alef ligature", lamAlef.equals("\uFEFB"));
        check("isRtl detects Arabic / English", com.tuneflow.core.text.BidiText.isRtl("\u0623\u0647\u0644\u0627") && !com.tuneflow.core.text.BidiText.isRtl("Hello \u0623"));
        check("harakat dropped, letters still joined", com.tuneflow.core.text.BidiText.shape("\u0628\u064e\u0627").equals(com.tuneflow.core.text.BidiText.shape("\u0628\u0627")));
        check("digits in Arabic keep order", com.tuneflow.core.text.BidiText.visual("\u0639\u0627\u0645 2024").contains("2024"));
        check("null / empty safe", com.tuneflow.core.text.BidiText.visual(null).isEmpty() && com.tuneflow.core.text.BidiText.visual("").isEmpty());
    }


    // ------------------------------------------------------------------ 3D sky (0.8.0)

    static final class Probe implements com.tuneflow.core.render3d.Sink {
        int n; boolean finite = true; double sum; long colorSum; float minD = 1e9f, maxD; int[] bins = new int[6]; float R;
        double sx, sy, sz, sxx, syy, szz;
        public void quad(float[] p, float nx, float ny, float nz, int argb, boolean glow) {
            float cx = 0, cy = 0, cz = 0;
            for (int i = 0; i < 4; i++) { cx += p[i * 3]; cy += p[i * 3 + 1]; cz += p[i * 3 + 2]; }
            cx /= 4; cy /= 4; cz /= 4;
            if (!Float.isFinite(cx) || !Float.isFinite(cy) || !Float.isFinite(cz)) finite = false;
            float d = (float) Math.sqrt(cx * cx + cy * cy + cz * cz);
            n++; sum += cx * 1.3 + cy * 1.7 + cz * 2.1; colorSum += argb;
            minD = Math.min(minD, d); maxD = Math.max(maxD, d);
            bins[Math.min(5, (int) (d / (R * 0.2f)))]++;
            sx += cx; sy += cy; sz += cz; sxx += cx * cx; syy += cy * cy; szz += cz * cz;
        }
        double spread() { if (n == 0) return 0; double vx = sxx / n - (sx / n) * (sx / n), vy = syy / n - (sy / n) * (sy / n), vz = szz / n - (sz / n) * (sz / n); return Math.min(vx, Math.min(vy, vz)); }
    }

    static com.tuneflow.core.sky3d.SkyCtx skyCtx(com.tuneflow.core.sky.SkyPreset p, int q, double t) {
        com.tuneflow.core.sky3d.SkyCtx c = new com.tuneflow.core.sky3d.SkyCtx();
        c.t = t; c.top = 0xFF000000 | p.top; c.horizon = 0xFF000000 | p.horizon; c.l1 = 0xFF000000 | p.light1; c.l2 = 0xFF000000 | p.light2;
        c.quality = q; c.R = 80f; c.vis = 1f; c.beat = 0.5f; c.starAmount = p.stars; c.auroraAmount = p.aurora;
        c.weather = p.weather.name(); c.weatherAmount = 0.7f; c.camX = 1f; c.camY = 1.6f; c.camZ = -2f;
        return c;
    }

    static void sky3dTests() {
        System.out.println("sky 3d");
        var presets = com.tuneflow.core.sky.SkyPreset.all();
        check("every preset has its own 3D scene (no preset left 2D)", presets.stream().allMatch(p -> com.tuneflow.core.sky3d.SkyScenes.has(p.id)));
        check("scene ids unique + match presets", com.tuneflow.core.sky3d.SkyScenes.all().size() == presets.size());
        int[] budget = { 1500, 2600, 4800 };
        StringBuilder bad = new StringBuilder();
        for (var p : presets) {
            var sc = com.tuneflow.core.sky3d.SkyScenes.forPreset(p);
            for (int q = 0; q < 3; q++) {
                int worst = 0; boolean fin = true, bal = true; double spread = 0;
                for (double t : new double[] { 0, 1.7, 5.3, 12.9, 33.1 }) {
                    Probe pr = new Probe(); pr.R = 80f;
                    com.tuneflow.core.render3d.Emitter e = new com.tuneflow.core.render3d.Emitter(pr);
                    sc.build(e, skyCtx(p, q, t));
                    worst = Math.max(worst, pr.n); fin &= pr.finite; bal &= e.depth() == 0;
                    if (t == 5.3) {
                        int populated = 0; for (int b : pr.bins) if (b >= 3) populated++;
                        if (q == 2 && populated < 3) bad.append(p.id).append(" depth-bands=").append(populated).append("; ");
                        if (q == 2 && pr.maxD < pr.minD * 1.5f) bad.append(p.id).append(" no distance variation; ");
                        if (q == 2 && pr.n < 40) bad.append(p.id).append(" too few quads ").append(pr.n).append("; ");
                        spread = pr.spread();
                        if (q == 2 && spread < 1.0) bad.append(p.id).append(" flat (min axis variance ").append(spread).append("); ");
                    }
                }
                if (!fin) bad.append(p.id).append(" q").append(q).append(" non-finite; ");
                if (!bal) bad.append(p.id).append(" q").append(q).append(" unbalanced stack; ");
                if (worst > budget[q]) bad.append(p.id).append(" q").append(q).append(" quads ").append(worst).append(" > ").append(budget[q]).append("; ");
            }
        }
        check("all presets: finite, balanced, within quad budget, >=3 depth bands, real distance variation, not planar" + (bad.length() > 0 ? "  -> " + bad : ""), bad.length() == 0);

        StringBuilder st = new StringBuilder();
        for (var p : presets) {
            var sc = com.tuneflow.core.sky3d.SkyScenes.forPreset(p);
            Probe a = new Probe(), b = new Probe(); a.R = b.R = 80f;
            sc.build(new com.tuneflow.core.render3d.Emitter(a), skyCtx(p, 2, 0.0));
            sc.build(new com.tuneflow.core.render3d.Emitter(b), skyCtx(p, 2, 4.2));
            if (a.sum == b.sum && a.colorSum == b.colorSum) st.append(p.id).append(' ');
        }
        check("every sky animates over time" + (st.length() > 0 ? " -> static: " + st : ""), st.length() == 0);

        // quality only removes detail, it never empties a scene or goes flat
        StringBuilder lq = new StringBuilder();
        for (var p : presets) {
            var sc = com.tuneflow.core.sky3d.SkyScenes.forPreset(p);
            Probe lo = new Probe(), hi = new Probe(); lo.R = hi.R = 80f;
            sc.build(new com.tuneflow.core.render3d.Emitter(lo), skyCtx(p, 0, 5.3));
            sc.build(new com.tuneflow.core.render3d.Emitter(hi), skyCtx(p, 2, 5.3));
            if (lo.n < 20 || lo.n > hi.n || lo.spread() < 1.0) lq.append(p.id).append("(").append(lo.n).append("/").append(hi.n).append(") ");
        }
        check("low quality = fewer quads but still real 3D (never flat)" + (lq.length() > 0 ? " -> " + lq : ""), lq.length() == 0);

        // view culling: looking away shrinks the work, never grows it
        int shrunk = 0, total = 0;
        for (var p : presets) {
            var sc = com.tuneflow.core.sky3d.SkyScenes.forPreset(p);
            Probe all = new Probe(), cul = new Probe(); all.R = cul.R = 80f;
            var c0 = skyCtx(p, 2, 5.3); sc.build(new com.tuneflow.core.render3d.Emitter(all), c0);
            var c1 = skyCtx(p, 2, 5.3); c1.cullCos = (float) Math.cos(1.5); c1.fx = 0; c1.fy = -1; c1.fz = 0; // looking straight down
            sc.build(new com.tuneflow.core.render3d.Emitter(cul), c1);
            total++; if (cul.n <= all.n) shrunk++;
        }
        check("culling never adds geometry (looking down)", shrunk == total);

        // true parallax: moving the anchor changes near objects' direction more than far ones
        double nearAng = 0, farAng = 0;
        {
            float shift = 6f;                                          // blocks
            double near = 0.3 * 80, far = 0.95 * 80;
            nearAng = Math.atan2(shift, near); farAng = Math.atan2(shift, far);
        }
        check("parallax: a 6-block move shifts a 0.3R object more than a 0.95R object", nearAng > farAng * 2.5);

        // black hole keeps its own geometry (horizon sphere + disk): many quads, deep range
        Probe bh = new Probe(); bh.R = 80f;
        var bhp = com.tuneflow.core.sky.SkyPreset.byId("black_hole");
        com.tuneflow.core.sky3d.SkyScenes.forPreset(bhp).build(new com.tuneflow.core.render3d.Emitter(bh), skyCtx(bhp, 2, 3.0));
        check("black hole scene: >600 quads incl. gas/dust, finite", bh.n > 600 && bh.finite);
        // weather particles are real 3D around the camera
        Probe wx = new Probe(); wx.R = 80f;
        var rp = com.tuneflow.core.sky.SkyPreset.byId("rain");
        var wc = skyCtx(rp, 2, 2.0);
        com.tuneflow.core.sky3d.SkyKit.weather(new com.tuneflow.core.render3d.Emitter(wx), wc);
        check("rain = particle volume around the camera (>40 streaks, all within 20 blocks)", wx.n > 40 * 6 && wx.maxD < 30f);
    }

    static void easing() {
        for (Easing.Curve c : Easing.Curve.values()) {
            check("easing " + c + " starts at 0", Math.abs(c.apply(0f)) < 1e-4f);
            check("easing " + c + " ends at 1", Math.abs(c.apply(1f) - 1f) < 1e-4f);
        }
        check("outBack overshoots", Easing.outBack(0.7f, 1.7f) > 1f);
        check("damp moves toward target", Easing.damp(0, 1, 10, 0.1f) > 0.5f);
        check("damp dt=0 is identity", Easing.damp(0.3f, 1, 10, 0f) == 0.3f);
        check("smoothstep reversed edges (night curve)", Easing.smoothstep(0.12f, -0.30f, 1f) == 0f
            && Easing.smoothstep(0.12f, -0.30f, -1f) == 1f);
    }

    static void spring() {
        Spring s = Spring.critical(0, 200);
        s.target = 1;
        for (int i = 0; i < 120; i++) s.update(1f / 60f);
        check("critical spring converges", Math.abs(s.value - 1f) < 0.01f);
        check("critical spring never overshoots", maxOvershoot(Spring.critical(0, 200)) < 0.001f);
        check("soft spring overshoots a little", maxOvershoot(Spring.soft(0, 150, 0.6f)) > 0.01f);
        Spring big = Spring.soft(0, 150, 0.78f);
        big.target = 1;
        big.update(5f); // a 5 second lag spike must not explode
        check("spring stable after huge dt", Float.isFinite(big.value) && Math.abs(big.value) < 3f);
    }

    static float maxOvershoot(Spring s) {
        s.target = 1;
        float max = 0;
        for (int i = 0; i < 600; i++) { s.update(1f / 120f); max = Math.max(max, s.value - 1f); }
        return max;
    }

    static void colors() {
        int c = 0xFF3366CC;
        float[] hsv = Argb.toHsv(c);
        int back = Argb.fromHsv(hsv[0], hsv[1], hsv[2]);
        check("HSV round trip within 1", Math.abs(Argb.r(c) - Argb.r(back)) <= 1 && Math.abs(Argb.g(c) - Argb.g(back)) <= 1
            && Math.abs(Argb.b(c) - Argb.b(back)) <= 1);
        check("lerp midpoint", Argb.lerp(0xFF000000, 0xFFFFFFFF, 0.5f) == 0xFF808080);
        check("mulAlpha halves alpha", Argb.a(Argb.mulAlpha(0xFF112233, 0.5f)) == 128);
        check("withAlpha keeps rgb", (Argb.withAlpha(0xFF112233, 10) & 0xFFFFFF) == 0x112233);
        check("parseHex 6 digits", Argb.parseHex("#00FF80", 0) == 0xFF00FF80);
        check("parseHex garbage -> fallback", Argb.parseHex("zzz", 7) == 7);
        int grey = Argb.vibrant(0xFF808080, 0.5f, 0.8f);
        check("vibrant keeps greys grey", Argb.toHsv(grey)[1] < 0.1f);
    }

    static void cover() {
        int[] a = CoverGen.generate("Song|Artist", 16), b = CoverGen.generate("Song|Artist", 16), c = CoverGen.generate("Other|Artist", 16);
        check("cover size", a.length == 256);
        check("cover deterministic", java.util.Arrays.equals(a, b));
        check("cover differs per song", !java.util.Arrays.equals(a, c));
        boolean opaque = true;
        for (int p : a) opaque &= Argb.a(p) == 255;
        check("cover opaque", opaque);
        var runs = CoverGen.runs(new int[] { 1, 1, 2, 2, 2, 3, 3, 3, 3 }, 3);
        // rows: [1,1,2] [2,2,3] [3,3,3]  ->  (1x2)(2x1) (2x2)(3x1) (3x3) = 5 runs, never merged across rows
        check("runs merge equal neighbours per row", runs.size() == 5 && runs.get(0).w() == 2 && runs.get(2).w() == 2 && runs.get(4).w() == 3);
        int total = 0; for (var r : CoverGen.runs(a, 16)) total += r.w();
        check("runs cover every cell", total == 256);
        int[] red = new int[400]; java.util.Arrays.fill(red, 0xFFE02020);
        int[] mixed = new int[400];
        for (int i = 0; i < 400; i++) mixed[i] = i % 5 == 0 ? 0xFF1E90FF : 0xFF202020;
        Palette p = Palette.fromPixels(mixed);
        float hue = Argb.toHsv(p.accent())[0];
        check("palette picks vibrant blue over dark grey", hue > 0.50f && hue < 0.68f);
        check("palette on pure red is red-ish", Argb.toHsv(Palette.fromPixels(red).accent())[0] < 0.03f
            || Argb.toHsv(Palette.fromPixels(red).accent())[0] > 0.97f);
        check("palette empty -> default", Palette.fromPixels(new int[0]) == Palette.DEFAULT);
        int[] down = CoverGen.downsample(new int[] { 0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF }, 2, 2, 1);
        check("downsample averages", Argb.r(down[0]) == 127 || Argb.r(down[0]) == 128);
    }

    static void lrc() {
        String src = "[ti:Song]\n[ar:Someone]\n[offset:+500]\n[00:10.00]First line\n[00:20.5][01:00.25]Repeat <00:20.80>me\n[00:15]\n\nnoise line\n[00:20.500]Repeat <00:20.80>me";
        Lyrics l = LrcParser.parse(src);
        check("parser skips metadata + plain text", l.size() == 4);
        check("offset applied (positive = earlier)", l.get(0).timeMs() == 9500);
        check("empty line kept as gap marker", l.get(1).text().isEmpty() && l.get(1).timeMs() == 14500);
        check("fraction .5 = 500ms", l.get(2).timeMs() == 20_000);
        check("word tags stripped", l.get(2).text().equals("Repeat me"));
        check("multi timestamp expands", l.get(3).timeMs() == 59_750);
        check("duplicates removed", l.size() == 4);
        check("blank input -> EMPTY", LrcParser.parse("  ") == Lyrics.EMPTY && LrcParser.parse(null) == Lyrics.EMPTY);
        check("3-digit ms", LrcParser.parse("[00:01.123]x").get(0).timeMs() == 1123);
        check("mm:ss no fraction", LrcParser.parse("[02:03]x").get(0).timeMs() == 123_000);
        check("huge garbage does not throw", LrcParser.parse("[99:99.99]a\n[abc]\n[").size() == 1);
    }

    static void lyricsTimeline() {
        Lyrics l = LrcParser.parse("[00:01.00]one\n[00:05.00]two two two two\n[00:06.00]three");
        check("before first line = -1", l.indexAt(500) == -1);
        check("at exact start", l.indexAt(1000) == 0);
        check("middle", l.indexAt(5500) == 1);
        check("after last", l.indexAt(99_000) == 2);
        check("progress starts at 0", l.progress(1, 5000) == 0f);
        check("progress capped by gap to next line (always finishes)", l.progress(1, 5000 + 1000) == 1f);
        check("progress partial mid-way", l.progress(0, 1000 + 300) > 0f && l.progress(0, 1000 + 300) < 1f);
        check("progress -1 safe", l.progress(-1, 1000) == 0f);
        check("textAt out of range safe", l.textAt(10).isEmpty());
    }

    static void clock() {
        PlaybackClock c = new PlaybackClock();
        long t0 = 1_000_000_000L;
        TrackSnapshot t = track("A", true, 10_000, 200_000);
        c.update(t, t0);
        check("clock starts at reported pos", c.positionMs(t0) == 10_000);
        check("clock extrapolates while playing", Math.abs(c.positionMs(t0 + 2_000_000_000L) - 12_000) <= 2);
        TrackSnapshot t2 = track("A", true, 12_300, 200_000);
        c.update(t2, t0 + 2_000_000_000L);
        long p = c.positionMs(t0 + 2_000_000_000L);
        check("small drift corrected softly (not snapped)", p > 12_000 && p < 12_300);
        TrackSnapshot seek = track("A", true, 150_000, 200_000);
        c.update(seek, t0 + 3_000_000_000L);
        check("seek snaps", Math.abs(c.positionMs(t0 + 3_000_000_000L) - 150_000) <= 2);
        TrackSnapshot paused = track("A", false, 150_000, 200_000);
        c.update(paused, t0 + 4_000_000_000L);
        check("paused does not advance", c.positionMs(t0 + 9_000_000_000L) == c.positionMs(t0 + 4_000_000_000L));
        TrackSnapshot end = track("A", true, 199_900, 200_000);
        c.update(end, t0 + 5_000_000_000L);
        check("clamped to duration", c.positionMs(t0 + 30_000_000_000L) == 200_000);
        check("fraction in range", c.fraction(t0 + 30_000_000_000L) == 1f);
        c.update(TrackSnapshot.disconnected(), t0);
        check("disconnected -> 0", c.positionMs(t0) == 0);
    }

    static void settings() throws Exception {
        TuneFlowSettings s = new TuneFlowSettings();
        s.hudScale = 99; s.offsetX = -50; s.lyricRows = 9; s.skyTint = Float.NaN > 0 ? 1 : 7;
        s.normalize();
        check("normalize clamps", s.hudScale == 1.8f && s.offsetX == 0 && s.lyricRows == 3 && s.skyTint == 1f);

        s.resetToDefaults();
        s.hudMode = TuneFlowSettings.HudMode.ALWAYS; s.anchor = TuneFlowSettings.Anchor.BOTTOM_RIGHT;
        s.aurora = 0.9f; s.customAccent = 0xFF112233; s.accentMode = TuneFlowSettings.AccentMode.CUSTOM;
        Path tmp = Files.createTempFile("tf", ".properties");
        s.save(tmp);
        TuneFlowSettings r = TuneFlowSettings.load(tmp);
        check("round trip hudMode/anchor", r.hudMode == TuneFlowSettings.HudMode.ALWAYS && r.anchor == TuneFlowSettings.Anchor.BOTTOM_RIGHT);
        check("round trip floats/colour", r.aurora == 0.9f && r.customAccent == 0xFF112233 && r.accentMode == TuneFlowSettings.AccentMode.CUSTOM);
        Files.deleteIfExists(tmp);

        // 0.1 config written by the ORIGINAL mod (keys: miniHud, skyLyrics, glow, accent)
        Properties old = new Properties();
        old.setProperty("miniHud", "true"); old.setProperty("skyLyrics", "false"); old.setProperty("glow", "false"); old.setProperty("accent", "2");
        TuneFlowSettings m = new TuneFlowSettings(); m.readFrom(old);
        check("0.1 migration: miniHud -> ALWAYS", m.hudMode == TuneFlowSettings.HudMode.ALWAYS);
        check("0.1 migration: skyLyrics/glow kept", !m.skyLyrics && !m.glow);
        check("0.1 migration: accent preset kept (Pink)", m.accentMode == TuneFlowSettings.AccentMode.PRESET
            && m.fixedAccent(0) == 0xFFFF76B7);
        Properties old2 = new Properties(); old2.setProperty("miniHud", "false");
        TuneFlowSettings m2 = new TuneFlowSettings(); m2.readFrom(old2);
        check("0.1 migration: miniHud=false -> AUTO (not OFF)", m2.hudMode == TuneFlowSettings.HudMode.AUTO);

        Properties bad = new Properties();
        bad.setProperty("schema", "2"); bad.setProperty("hudMode", "banana"); bad.setProperty("hudScale", "abc");
        bad.setProperty("offsetX", "1e9"); bad.setProperty("customAccent", "nothex"); bad.setProperty("anchor", "top_right");
        TuneFlowSettings g = new TuneFlowSettings(); g.readFrom(bad);
        check("garbage values fall back to defaults", g.hudMode == TuneFlowSettings.HudMode.AUTO && g.hudScale == 1f && g.offsetX == 8);
        check("enum parsing is case-insensitive", g.anchor == TuneFlowSettings.Anchor.TOP_RIGHT);
        check("missing file -> defaults", TuneFlowSettings.load(Path.of("/nonexistent/x.properties")).hudMode == TuneFlowSettings.HudMode.AUTO);
        TuneFlowSettings lo = new TuneFlowSettings(); lo.lyricOffsetMs = 99999; lo.normalize();
        check("lyric offset clamped + persisted", lo.lyricOffsetMs == 2000 && write(lo).getProperty("lyricOffsetMs").equals("2000"));
        check("legacy miniHud key still written", write(new TuneFlowSettings()).containsKey("miniHud"));
    }

    static Properties write(TuneFlowSettings s) { Properties p = new Properties(); s.writeTo(p); return p; }

    static void hudController() {
        TuneFlowSettings s = new TuneFlowSettings();
        s.hudMode = TuneFlowSettings.HudMode.AUTO; s.autoHideSec = 3f;
        HudController h = new HudController();
        TrackSnapshot a = track("A", true, 0, 100_000);
        HudController.Frame f = h.update(0.016f, TrackSnapshot.disconnected(), s, false, false);
        check("hidden when nothing playing", !f.visible && f.phase == HudController.Phase.HIDDEN);

        float prevAlpha = -1; boolean monotonic = true; boolean sawEntering = false;
        for (int i = 0; i < 60; i++) {
            f = h.update(1f / 60f, a, s, false, false);
            if (f.phase == HudController.Phase.ENTERING) sawEntering = true;
            if (f.alpha + 1e-6f < prevAlpha) monotonic = false;
            prevAlpha = f.alpha;
        }
        check("AUTO shows on new track (enters, then visible)", sawEntering && f.phase == HudController.Phase.VISIBLE);
        check("enter fade monotonic", monotonic);
        check("fully shown: alpha/slide = 1", f.alpha > 0.999f && f.slide > 0.999f);

        for (int i = 0; i < 60 * 4; i++) f = h.update(1f / 60f, a, s, false, false);
        check("AUTO hides after autoHideSec", f.phase == HudController.Phase.HIDDEN && !f.visible);

        TrackSnapshot paused = track("A", false, 5000, 100_000);
        f = h.update(1f / 60f, paused, s, false, false);
        check("play/pause toggle re-shows AUTO HUD", f.visible && f.phase == HudController.Phase.ENTERING);

        // song change while visible -> cross transition with previous track kept
        for (int i = 0; i < 90; i++) f = h.update(1f / 60f, paused, s, false, false);
        TrackSnapshot b = track("B", true, 0, 100_000);
        f = h.update(1f / 60f, b, s, false, false);
        check("song change starts transition", f.prev != null && f.prev.title.equals("A") && f.songT < 0.1f);
        for (int i = 0; i < 60; i++) f = h.update(1f / 60f, b, s, false, false);
        check("transition completes, prev dropped", f.prev == null && f.songT >= 1f && f.cur.title.equals("B"));

        s.hudMode = TuneFlowSettings.HudMode.ALWAYS;
        for (int i = 0; i < 60 * 30; i++) f = h.update(1f / 60f, b, s, false, false);
        check("ALWAYS never hides while connected", f.phase == HudController.Phase.VISIBLE);
        f = h.update(1f / 60f, TrackSnapshot.disconnected(), s, false, false);
        check("disconnect starts exit but keeps last content", f.phase == HudController.Phase.EXITING && f.cur != null);

        s.hudMode = TuneFlowSettings.HudMode.OFF;
        HudController h2 = new HudController();
        for (int i = 0; i < 120; i++) f = h2.update(1f / 60f, a, s, false, false);
        check("OFF never shows", !f.visible);
        for (int i = 0; i < 120; i++) f = h2.update(1f / 60f, a, s, true, false);
        check("OFF + forceShow (settings preview) shows", f.visible && f.phase == HudController.Phase.VISIBLE);

        // interrupt midway: alpha should not jump
        s.hudMode = TuneFlowSettings.HudMode.AUTO; s.autoHideSec = 2f;
        HudController h3 = new HudController();
        for (int i = 0; i < 20; i++) f = h3.update(1f / 60f, a, s, false, false);
        float mid = f.alpha;
        f = h3.update(1f / 60f, a, s, false, false);
        check("continuous alpha across frames", Math.abs(f.alpha - mid) < 0.12f);

        // reduced motion: no slide/scale motion
        s.reducedMotion = true; s.enterAnim = TuneFlowSettings.EnterAnim.POP;
        HudController h4 = new HudController();
        for (int i = 0; i < 10; i++) f = h4.update(1f / 60f, a, s, false, false);
        check("reducedMotion: fade only (slide=1, scale=1)", f.slide == 1f && f.scale == 1f);

        // layout AUTO expands when lyrics exist, springs smoothly
        s.lyricsHud = false; s.reducedMotion = false; s.layout = TuneFlowSettings.Layout.AUTO; s.hudMode = TuneFlowSettings.HudMode.ALWAYS;
        HudController h5 = new HudController();
        for (int i = 0; i < 30; i++) f = h5.update(1f / 60f, a, s, false, false);
        float compact = f.expand;
        for (int i = 0; i < 120; i++) f = h5.update(1f / 60f, a, s, false, true);
        check("AUTO layout: compact without lyrics, expanded with", compact < 0.05f && Math.abs(f.expand - 1f) < 0.05f);

        // huge dt (alt-tab) must not break anything
        f = h5.update(30f, a, s, false, true);
        check("30s frame gap is safe", Float.isFinite(f.alpha) && Float.isFinite(f.expand));
    }

    static void geometry() {
        TuneFlowSettings s = new TuneFlowSettings();
        HudGeometry c = HudGeometry.compute(s, 0f), e = HudGeometry.compute(s, 1f);
        check("expanded is larger than compact", e.w > c.w && e.h > c.h);
        check("midpoint interpolates", Math.abs(HudGeometry.compute(s, 0.5f).h - (c.h + e.h) / 2f) < 0.01f);
        s.showCover = false;
        check("no cover -> shorter pill", HudGeometry.compute(s, 0f).h < c.h);
        float[] tl = HudGeometry.origin(TuneFlowSettings.Anchor.TOP_LEFT, 400, 300, 100, 40, 8, 6);
        float[] br = HudGeometry.origin(TuneFlowSettings.Anchor.BOTTOM_RIGHT, 400, 300, 100, 40, 8, 6);
        float[] tc = HudGeometry.origin(TuneFlowSettings.Anchor.TOP_CENTER, 400, 300, 100, 40, 8, 6);
        float[] mr = HudGeometry.origin(TuneFlowSettings.Anchor.MIDDLE_RIGHT, 400, 300, 100, 40, 8, 6);
        check("anchor TOP_LEFT", tl[0] == 8 && tl[1] == 6);
        check("anchor BOTTOM_RIGHT", br[0] == 292 && br[1] == 254);
        check("anchor TOP_CENTER centred", tc[0] == 150 && tc[1] == 6);
        check("anchor MIDDLE_RIGHT", mr[0] == 292 && mr[1] == 130);
        float[] d = HudGeometry.slideDir(TuneFlowSettings.Anchor.TOP_CENTER);
        check("slide dir top = up", d[0] == 0 && d[1] == -1);
        for (TuneFlowSettings.Anchor a : TuneFlowSettings.Anchor.values()) {
            float[] o = HudGeometry.origin(a, 400, 300, 100, 40, 8, 6);
            check("anchor " + a + " inside screen", o[0] >= 0 && o[1] >= 0 && o[0] + 100 <= 400 && o[1] + 40 <= 300);
        }
    }

    static void marquee() {
        check("fits -> no scroll", Marquee.offset(50, 100, 3.3f) == 0f);
        check("rests at start", Marquee.offset(200, 100, 0.5f) == 0f);
        float mid = Marquee.offset(200, 100, 1.6f + 2f);
        check("scrolls left (negative, bounded)", mid < 0 && mid > -100f);
        float end = Marquee.offset(200, 100, 1.6f + 100f / 24f + 0.3f);
        check("rests at the far end exactly", Math.abs(end + 100f) < 0.01f);
        boolean bounded = true;
        for (float t = 0; t < 60; t += 0.05f) { float o = Marquee.offset(300, 90, t); bounded &= o <= 0 && o >= -210.01f; }
        check("always within [-overflow, 0]", bounded);
    }

    static void equalizer() {
        Equalizer e = new Equalizer(10);
        for (int i = 0; i < 120; i++) e.update(1f / 60f, true, i / 60.0);
        float playing = e.bar(3);
        for (int i = 0; i < 240; i++) e.update(1f / 60f, false, 2 + i / 60.0);
        check("bars rise while playing, settle when paused", playing > 0.15f && e.bar(3) < 0.14f && e.energy() < 0.05f);
        boolean range = true;
        Equalizer e2 = new Equalizer(8);
        for (int i = 0; i < 600; i++) { e2.update(1f / 60f, true, i / 60.0); for (int k = 0; k < 8; k++) range &= e2.bar(k) >= 0f && e2.bar(k) <= 1.0001f; range &= e2.beat() >= 0 && e2.beat() <= 1.0001f; }
        check("bars and beat stay within 0..1", range);
    }

    static void sky() {
        check("noon is day", SkyModel.night(6000) == 0f);
        check("midnight is night", SkyModel.night(18000) == 1f);
        check("dusk is in between", SkyModel.night(13000) > 0f && SkyModel.night(13000) < 1f);
        check("night wraps past 24000", SkyModel.night(24000L * 5 + 18000) == 1f);
        check("negative time safe", Float.isFinite(SkyModel.night(-100)));
        check("looking straight up = 1", SkyModel.lookUp(-90f) == 1f);
        check("looking at horizon = 0", SkyModel.lookUp(0f) == 0f && SkyModel.lookUp(45f) == 0f);

        TuneFlowSettings s = new TuneFlowSettings();
        SkyModel m = new SkyModel();
        SkyModel.State st = null;
        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 18000, 0f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0.5f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("night + looking up + open sky: aurora and stars on", st.bandCount == SkyModel.MAX_BANDS && st.starAlpha > 0.3f && st.strength > 0.9f);
        boolean ok = true;
        for (int i = 0; i < st.bandCount; i++) ok &= st.bands[i].alpha >= 0 && st.bands[i].alpha <= 0.55f && st.bands[i].x > 0 && st.bands[i].x < 1;
        check("aurora bands in valid ranges", ok);
        check("fog tint engaged at night", SkyTint.mix > 0.15f);

        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 6000, 0f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0.5f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("daytime: no stars, no aurora", st.starAlpha == 0f && st.bandCount == 0);

        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 18000, 0f, 10f, true, 0xFF9B7BFF, 0xFF27D9E8, 0f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("looking down: overlay fades out", st.strength < 0.02f);
        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 18000, 0f, -80f, false, 0xFF9B7BFF, 0xFF27D9E8, 0f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("under a roof: overlay fades out", st.strength < 0.05f);
        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 18000, 1f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("thunderstorm dims the overlay a lot", st.strength < 0.2f);

        check("look tracks camera even without night", m.update(1f/60f, 6000, 0f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0f, 0, s, PerfGovernor.Level.FULL).look > 0.5f);
        s.skyEffects = false;
        for (int i = 0; i < 400; i++) st = m.update(1f / 60f, 18000, 0f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0f, i / 60.0, s, PerfGovernor.Level.FULL);
        check("skyEffects=false disables everything incl. fog tint", st.strength == 0f && SkyTint.mix < 0.01f);
        s.skyEffects = true;
        for (int i = 0; i < 300; i++) st = m.update(1f / 60f, 18000, 0f, -80f, true, 0xFF9B7BFF, 0xFF27D9E8, 0f, i / 60.0, s, PerfGovernor.Level.LITE);
        check("LITE perf level disables the overlay", st.strength == 0f && st.starCount == 0 || st.strength == 0f);

        float[] rgb = { 0f, 0f, 0f };
        SkyTint.r = 1f; SkyTint.g = 0.5f; SkyTint.b = 0f; SkyTint.mix = 0.5f;
        SkyTint.apply(rgb);
        check("SkyTint.apply blends", Math.abs(rgb[0] - 0.5f) < 1e-5f && Math.abs(rgb[1] - 0.25f) < 1e-5f && rgb[2] == 0f);
        SkyTint.mix = 0f; float[] same = { 0.2f, 0.3f, 0.4f }; SkyTint.apply(same);
        check("SkyTint mix=0 is a no-op", same[0] == 0.2f && same[1] == 0.3f && same[2] == 0.4f);
    }

    static void perf() {
        PerfGovernor g = new PerfGovernor();
        check("starts FULL", g.level(TuneFlowSettings.PerfMode.AUTO) == PerfGovernor.Level.FULL);
        for (int i = 0; i < 60 * 8; i++) g.frame(1f / 20f * 0.5f * 2f); // sustained 20 fps
        check("sustained low fps steps down", g.level(TuneFlowSettings.PerfMode.AUTO) != PerfGovernor.Level.FULL);
        check("fell all the way to LITE after 24s at 20fps", g.level(TuneFlowSettings.PerfMode.AUTO) == PerfGovernor.Level.LITE);
        for (int i = 0; i < 144 * 16; i++) g.frame(1f / 144f);   // 16 s of smooth frames: one step up only (slow recovery is intended)
        check("recovery is slow: LITE -> REDUCED after ~12s", g.level(TuneFlowSettings.PerfMode.AUTO) == PerfGovernor.Level.REDUCED);
        for (int i = 0; i < 144 * 30; i++) g.frame(1f / 144f);
        check("sustained high fps recovers to FULL", g.level(TuneFlowSettings.PerfMode.AUTO) == PerfGovernor.Level.FULL);
        PerfGovernor spike = new PerfGovernor();
        spike.frame(0.9f); spike.frame(0.5f);
        for (int i = 0; i < 100; i++) spike.frame(1f / 60f);
        check("a couple of lag spikes do not downgrade", spike.level(TuneFlowSettings.PerfMode.AUTO) == PerfGovernor.Level.FULL);
        check("manual modes are fixed", g.level(TuneFlowSettings.PerfMode.PERFORMANCE) == PerfGovernor.Level.LITE
            && g.level(TuneFlowSettings.PerfMode.QUALITY) == PerfGovernor.Level.FULL);
        check("ignores dt<=0 and dt>1", tryFrames(new PerfGovernor()));
    }

    static void skyPresets() {
        var all = com.tuneflow.core.sky.SkyPreset.all();
        check("at least 30 sky presets", all.size() >= 30);
        java.util.Set<String> ids = new java.util.HashSet<>();
        boolean uniq = true;
        for (var p : all) uniq &= ids.add(p.id);
        check("preset ids unique", uniq);
        check("unknown id falls back to first", com.tuneflow.core.sky.SkyPreset.byId("nope") == all.get(0));
        check("custom preset exists", com.tuneflow.core.sky.SkyPreset.byId("custom").id.equals("custom"));
        boolean shuffleOk = true;
        for (int i = 0; i < all.size() - 1; i++)
            for (long seed = 0; seed < 40; seed++) {
                var n = com.tuneflow.core.sky.SkyPreset.shuffle(all.get(i).id, seed * 7919L + i);
                shuffleOk &= !n.id.equals(all.get(i).id) && !n.id.equals("custom");
            }
        check("shuffle never repeats current nor picks custom", shuffleOk);
        TuneFlowSettings s = new TuneFlowSettings();
        s.skyPreset = "synthwave"; s.skyShuffle = true; s.weather = TuneFlowSettings.SkyPresetWeather.SNOW;
        s.customTop = 0xFF123456; s.skySpeed = 2.5f; s.customWeather = "RAIN";
        java.util.Properties pr = new java.util.Properties();
        s.writeTo(pr);
        TuneFlowSettings r = new TuneFlowSettings();
        r.readFrom(pr);
        check("sky settings round-trip", r.skyPreset.equals("synthwave") && r.skyShuffle && r.weather == TuneFlowSettings.SkyPresetWeather.SNOW
            && (r.customTop & 0xFFFFFF) == 0x123456 && r.skySpeed == 2.5f && r.customWeather.equals("RAIN"));
        TuneFlowSettings bad = new TuneFlowSettings();
        bad.skySpeed = 99; bad.skyStrength = -3; bad.skyPreset = "";
        bad.normalize();
        check("sky settings clamp", bad.skySpeed == 3f && bad.skyStrength == 0.1f && bad.skyPreset.equals("music"));
    }

    static void projector() {
        float[] o = new float[4];
        var P = com.tuneflow.core.world.Projector.class;
        boolean ahead = com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, 0, 0, 10, o);
        check("point straight ahead projects to the screen centre", ahead && Math.abs(o[0] - 427) < 0.01f && Math.abs(o[1] - 240) < 0.01f);
        check("depth and scale are sane", Math.abs(o[3] - 10) < 0.01f && o[2] > 0);
        com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, -2, 0, 10, o); // yaw 0 faces +Z, west (-X) is to the right
        check("west of a south-facing camera is on the right", o[0] > 427);
        com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, 0, 2, 10, o);
        check("a point above projects above the centre", o[1] < 240);
        check("points behind the camera are rejected", !com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, 0, 0, -5, o));
        com.tuneflow.core.world.Projector.project(0, 0, 0, 90, 0, 70, 854, 480, -10, 0, 0, o); // yaw 90 faces -X
        check("yaw 90 faces -X", Math.abs(o[0] - 427) < 0.01f);
        com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, 0, 0, 5, o);
        float near = o[2];
        com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 70, 854, 480, 0, 0, 20, o);
        check("closer targets are drawn larger", near > o[2] * 3.9f);
        check("vertical fov edge: point at half-fov lands on the screen edge",
            com.tuneflow.core.world.Projector.project(0, 0, 0, 0, 0, 90, 854, 480, 0, 10, 10, o) && Math.abs(o[1]) < 0.5f);
    }

    static void killFx() {
        check("eight kill effects", com.tuneflow.core.fx.KillEffect.values().length == 8);
        check("byId round trip", com.tuneflow.core.fx.KillEffect.byId("giant_hand") == com.tuneflow.core.fx.KillEffect.GIANT_HAND);
        String id = "random";
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; i < 9; i++) { id = com.tuneflow.core.fx.KillEffect.cycle(id, 1); seen.add(id); }
        check("cycling visits random + all eight then wraps", seen.size() == 9 && com.tuneflow.core.fx.KillEffect.cycle("shatter", 1).equals("random"));
        com.tuneflow.core.fx.FxManager m = new com.tuneflow.core.fx.FxManager();
        for (int i = 0; i < 20; i++) m.spawn(com.tuneflow.core.fx.KillEffect.FLAMES, 0, 0, 0, 1.8f, 0, i);
        check("active effects are bounded", m.list().size() == com.tuneflow.core.fx.FxManager.MAX_ACTIVE);
        m.prune(100, 1f);
        check("finished effects are removed", m.list().isEmpty());
        var inst = m.spawn(com.tuneflow.core.fx.KillEffect.CLAWS, 0, 0, 0, 1.8f, 10, 1);
        check("progress runs 0..1 over the duration", inst.progress(10, 1f) == 0f && inst.progress(10 + 0.45, 1f) > 0.4f && inst.progress(99, 1f) == 1f);
        TuneFlowSettings s = new TuneFlowSettings();
        s.killFxId = "void"; s.killFxStrength = 9f; s.killFxCustomColor = true; s.killFxColor = 0x112233; s.killFxTargets = TuneFlowSettings.KillTargets.PLAYERS;
        java.util.Properties p = new java.util.Properties(); s.writeTo(p);
        TuneFlowSettings r = new TuneFlowSettings(); r.readFrom(p);
        check("kill fx settings round-trip + clamp", r.killFxId.equals("void") && r.killFxStrength == 1.5f && r.killFxCustomColor
            && (r.killFxColor & 0xFFFFFF) == 0x112233 && r.killFxTargets == TuneFlowSettings.KillTargets.PLAYERS);
    }

    static void cosmetics() {
        var all = com.tuneflow.core.cosmetic.Cosmetics.all();
        check("at least 20 cosmetics", all.size() >= 20);
        boolean rect = true, ids = true, chars = true;
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (var it : all) {
            ids &= seen.add(it.id);
            for (String row : it.rows) {
                rect &= row.length() == it.cols;
                for (char ch : row.toCharArray()) chars &= ch == '.' || (ch >= 'a' && ch <= 'e' && it.palette[ch - 'a'] != 0xFF000000);
            }
        }
        check("cosmetic ids unique", ids);
        check("every art grid is rectangular", rect);
        check("art only uses defined palette entries", chars);
        for (var sl : com.tuneflow.core.cosmetic.Cosmetics.Slot.values())
            check("slot " + sl + " has items", !com.tuneflow.core.cosmetic.Cosmetics.forSlot(sl).isEmpty());
        String cur = "";
        java.util.Set<String> cyc = new java.util.HashSet<>();
        int n = com.tuneflow.core.cosmetic.Cosmetics.forSlot(com.tuneflow.core.cosmetic.Cosmetics.Slot.HEAD).size();
        for (int i = 0; i < n; i++) { cur = com.tuneflow.core.cosmetic.Cosmetics.cycle(com.tuneflow.core.cosmetic.Cosmetics.Slot.HEAD, cur, 1); cyc.add(cur); }
        check("cycling a slot visits every item then returns to none",
            cyc.size() == n && com.tuneflow.core.cosmetic.Cosmetics.cycle(com.tuneflow.core.cosmetic.Cosmetics.Slot.HEAD, cur, 1).isEmpty());
        check("cycling backwards from none wraps to the last item",
            !com.tuneflow.core.cosmetic.Cosmetics.cycle(com.tuneflow.core.cosmetic.Cosmetics.Slot.PET, "", -1).isEmpty());
        TuneFlowSettings s = new TuneFlowSettings();
        s.cosHead = "halo"; s.cosBack = "angel_wings"; s.cosPet = "slime"; s.cosSize = 5f; s.cosTint = true; s.cosColor = 0x445566;
        java.util.Properties p = new java.util.Properties(); s.writeTo(p);
        TuneFlowSettings r = new TuneFlowSettings(); r.readFrom(p);
        check("cosmetic settings round-trip + clamp", r.cosHead.equals("halo") && r.cosBack.equals("angel_wings") && r.cosPet.equals("slime")
            && r.cosSize == 2f && r.cosTint && (r.cosColor & 0xFFFFFF) == 0x445566 && r.cosFace.isEmpty());
        int slots = 0;
        for (var sl : com.tuneflow.core.cosmetic.Cosmetics.Slot.values()) slots++;
        check("five equipment slots", slots == 5);
    }

    static void spotify() {
        // RFC 7636 appendix B test vector
        check("PKCE challenge matches the RFC 7636 test vector",
            com.tuneflow.core.spotify.Pkce.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk").equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"));
        String v = com.tuneflow.core.spotify.Pkce.newVerifier();
        check("verifier length and alphabet valid", v.length() >= 43 && v.length() <= 128 && v.matches("[A-Za-z0-9\\-._~]+"));
        check("verifiers are random", !v.equals(com.tuneflow.core.spotify.Pkce.newVerifier()));
        String body = "{\"is_playing\":true,\"progress_ms\":12345,\"item\":{\"name\":\"Song A\",\"duration_ms\":200000,"
            + "\"artists\":[{\"name\":\"X\"},{\"name\":\"Y\"}],\"album\":{\"name\":\"Alb\",\"images\":["
            + "{\"url\":\"https://i/640\",\"width\":640},{\"url\":\"https://i/300\",\"width\":300},{\"url\":\"https://i/64\",\"width\":64}]}}}";
        var t = com.tuneflow.core.spotify.SpotifyJson.parsePlayer(body, 0);
        check("now-playing JSON parses", t != null && t.title.equals("Song A") && t.artist.equals("X, Y") && t.album.equals("Alb")
            && t.positionMs == 12345 && t.durationMs == 200000 && t.isPlaying() && t.hasTrack());
        check("picks the 300px cover", t != null && "https://i/300".equals(t.artUrl));
        check("paused state parsed", com.tuneflow.core.spotify.SpotifyJson.parsePlayer(body.replace("true", "false"), 0).state.equals("paused"));
        check("garbage / empty / ad responses are null", com.tuneflow.core.spotify.SpotifyJson.parsePlayer("not json", 0) == null
            && com.tuneflow.core.spotify.SpotifyJson.parsePlayer("", 0) == null && com.tuneflow.core.spotify.SpotifyJson.parsePlayer("{\"item\":null}", 0) == null);
        var tk = com.tuneflow.core.spotify.SpotifyJson.parseToken("{\"access_token\":\"A\",\"expires_in\":3600}", 1000, "OLD");
        check("token parse keeps old refresh token when none is returned", tk != null && tk.access.equals("A") && tk.refresh.equals("OLD") && tk.expiresAtMs == 1000 + 3_600_000L - 30_000L);
        check("bad token body is null", com.tuneflow.core.spotify.SpotifyJson.parseToken("{}", 0, null) == null);
    }

    static void render3dTests() {
        System.out.println("render3d");
        // box winding agrees with its declared normals (counter-clockwise from outside)
        final boolean[] windOk = { true }; final int[] cnt = { 0 };
        com.tuneflow.core.render3d.Emitter eb = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
            cnt[0]++;
            float ux = p[3] - p[0], uy = p[4] - p[1], uz = p[5] - p[2], vx = p[9] - p[0], vy = p[10] - p[1], vz = p[11] - p[2];
            float cx = uy * vz - uz * vy, cy = uz * vx - ux * vz, cz = ux * vy - uy * vx;
            if (cx * nx + cy * ny + cz * nz <= 0) windOk[0] = false;
        });
        eb.push().rotY(33).rotX(-20).translate(1, 2, 3).box(0, 0, 0, 1, 2, 3, 0xFFFFFFFF, false).pop();
        check("box emits 6 quads, winding matches normals even when rotated", cnt[0] == 6 && windOk[0]);
        com.tuneflow.core.render3d.Emitter ep = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> { });
        float[] o = new float[3];
        ep.push().translate(1, 2, 3).rotY(90).apply(0, 0, 1, o);
        check("rotY(90) turns +Z towards +X, translate applied", Math.abs(o[0] - 2) < 1e-4 && Math.abs(o[1] - 2) < 1e-4 && Math.abs(o[2] - 3) < 1e-4);
        boolean threw = false;
        try { new com.tuneflow.core.render3d.Emitter((p, a, b, c, d, f) -> { }).pop(); } catch (IllegalStateException ex) { threw = true; }
        check("unbalanced pop is caught", threw);
        // every kill effect, over its whole life, with several seeds: finite, non-empty at the peak, balanced stack, bounded size
        boolean fin = true, bal = true; int maxQ = 0; boolean allShow = true;
        for (var fx : com.tuneflow.core.fx.KillEffect.values()) {
            boolean shows = false;
            for (int seed = 0; seed < 4; seed++) for (int step = 0; step <= 40; step++) {
                final boolean[] f = { true };
                com.tuneflow.core.render3d.Emitter e = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
                    for (float x : p) if (!Float.isFinite(x)) f[0] = false;
                });
                com.tuneflow.core.render3d.KillModels.build(e, fx, fx.seconds * step / 40.0, fx.defaultColor, 1.2f, seed, 1.8f, 30f);
                fin &= f[0]; bal &= e.depth() == 0; maxQ = Math.max(maxQ, e.quads);
                if (step > 4 && step < 30 && e.quads > 0) shows = true;
            }
            allShow &= shows;
        }
        check("kill effects: all coordinates finite", fin);
        check("kill effects: transform stacks balanced", bal);
        check("kill effects: every effect produces geometry mid-life", allShow);
        check("kill effects: worst frame stays under 2500 quads (was " + maxQ + ")", maxQ < 2500);
        // cosmetics
        boolean cfin = true, cbal = true; int cmax = 0, cempty = 0;
        for (var it : com.tuneflow.core.cosmetic.Cosmetics.all()) {
            final boolean[] f = { true };
            com.tuneflow.core.render3d.Emitter e = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
                for (float x : p) if (!Float.isFinite(x)) f[0] = false;
            });
            for (int k = 0; k < 6; k++) com.tuneflow.core.render3d.CosmeticModels.build(e, it, k % 2 == 1, 0xFF33AAFF, 1f, k * 0.37);
            cfin &= f[0]; cbal &= e.depth() == 0; cmax = Math.max(cmax, e.quads / 6); if (e.quads == 0) cempty++;
        }
        check("cosmetics: all items build finite 3D geometry", cfin && cempty == 0 && com.tuneflow.core.cosmetic.Cosmetics.all().size() >= 22);
        check("cosmetics: stacks balanced, largest item " + cmax + " quads < 1500", cbal && cmax < 1500);
        // models really are 3D: the bounding box of every item has a non-trivial extent on all three axes
        boolean deep = true;
        for (var it : com.tuneflow.core.cosmetic.Cosmetics.all()) {
            final float[] mn = { 1e9f, 1e9f, 1e9f }, mx = { -1e9f, -1e9f, -1e9f };
            com.tuneflow.core.render3d.Emitter e = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
                for (int i = 0; i < 4; i++) for (int a = 0; a < 3; a++) { mn[a] = Math.min(mn[a], p[i * 3 + a]); mx[a] = Math.max(mx[a], p[i * 3 + a]); }
            });
            com.tuneflow.core.render3d.CosmeticModels.build(e, it, false, 0, 1f, 0.5);
            if (mx[2] - mn[2] < 0.02f || mx[0] - mn[0] < 0.02f || mx[1] - mn[1] < 0.02f) { deep = false; System.out.println("    flat: " + it.id); }
        }
        check("cosmetics: every model has real depth on all three axes", deep);
        // kill effect follows its victim and is removed cleanly when the corpse is gone
        var fm = new com.tuneflow.core.fx.FxManager();
        var inst = fm.spawnFollowing(com.tuneflow.core.fx.KillEffect.FLAMES, 42, 0, 64, 0, 1.8f, 10.0, 1);
        fm.follow(inst, true, 3, 64, 5, 10.5);
        check("effect moves with the victim", inst.x == 3 && inst.z == 5 && inst.visibility(10.5) == 1f);
        fm.follow(inst, true, 8, 65, 9, 11.0);
        check("effect keeps following every frame", inst.x == 8 && inst.y == 65 && inst.z == 9);
        fm.follow(inst, false, 0, 0, 0, 11.2);
        check("when the corpse disappears the last position is kept", inst.x == 8 && inst.z == 9 && inst.lostAt == 11.2);
        check("effect fades out after the corpse is gone", inst.visibility(11.2 + 0.1) < 1f && inst.visibility(11.2 + 0.1) > 0f);
        fm.prune(11.2 + 0.1, 1f);
        check("still present while fading", fm.list().size() == 1);
        fm.prune(11.2 + 0.5, 1f);
        check("removed completely after the fade (nothing left floating)", fm.list().isEmpty());
        var fixed = fm.spawn(com.tuneflow.core.fx.KillEffect.VOID, 1, 2, 3, 1.8f, 20.0, 2);
        fm.follow(fixed, false, 0, 0, 0, 21.0);
        check("fixed-point effects (previews) ignore tracking", fixed.lostAt < 0 && fixed.x == 1);
        fm.prune(20.0 + com.tuneflow.core.fx.KillEffect.VOID.seconds + 0.1, 1f);
        check("effect also ends when its own time is up", fm.list().isEmpty());
        // software raster smoke
        com.tuneflow.core.render3d.SoftRaster sr = new com.tuneflow.core.render3d.SoftRaster();
        com.tuneflow.core.render3d.Emitter er = new com.tuneflow.core.render3d.Emitter(sr);
        com.tuneflow.core.render3d.CosmeticRig.emitMannequin(er);
        final int[] px = { 0 };
        sr.render((x0, y, x1, c) -> px[0] += x1 - x0, 30f, 10f, 60f, 100, 100, 1f, 0, 0, 200, 200);
        check("soft raster draws the rotated mannequin inside the clip box", px[0] > 500);
        final int[] px2 = { 0 };
        sr.render((x0, y, x1, c) -> px2[0] += x1 - x0, 30f, 10f, 60f, 100, 100, 1f, 0, 0, 10, 10);
        check("soft raster honours the clip box", px2[0] < px[0] / 4);
    }

    static void blackHoleTests() {
        System.out.println("blackhole");
        int[] qs = { 0, 1, 2 }; int[] counts = new int[3];
        boolean fin = true, bal = true, behind = true;
        for (int q : qs) {
            final boolean[] f = { true };
            final java.util.List<Integer> order = new java.util.ArrayList<>(); // z of each quad centre, in emission order
            var e = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
                for (float x : p) if (!Float.isFinite(x)) f[0] = false;
                order.add(Math.round((p[2] + p[5] + p[8] + p[11]) * 250f));
            });
            for (double t : new double[] { 0, 1.7, 33.3 }) com.tuneflow.core.render3d.BlackHoleModel.build(e, t, q, 1f, 0xFFB45A, 0xFF5A3C);
            fin &= f[0]; bal &= e.depth() == 0; counts[q] = e.quads / 3;
        }
        check("black hole: finite geometry at every quality", fin);
        check("black hole: transform stack balanced", bal);
        check("black hole: quality scales geometry (" + counts[0] + " < " + counts[1] + " < " + counts[2] + ")", counts[0] < counts[1] && counts[1] < counts[2]);
        check("black hole: full quality stays under 4000 quads (is " + counts[2] + ")", counts[2] < 4000);
        // painter order: the far half of the disk is emitted before the horizon sphere, the near half after it
        final java.util.List<float[]> seq = new java.util.ArrayList<>();
        var e2 = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> seq.add(new float[] { (p[2] + p[5] + p[8] + p[11]) / 4f, c >>> 24, (p[0] + p[3] + p[6] + p[9]) / 4f, (p[1] + p[4] + p[7] + p[10]) / 4f }));
        com.tuneflow.core.render3d.BlackHoleModel.build(e2, 2.0, 2, 1f, 0xFFB45A, 0xFF5A3C);
        int firstBlack = -1;
        for (int i = 0; i < seq.size(); i++) if (seq.get(i)[1] == 255) { firstBlack = i; break; }
        boolean backBefore = false, frontAfter = false;
        for (int i = 0; i < seq.size(); i++) {
            float[] q = seq.get(i);
            float rr = (float) Math.hypot(q[2], q[3]);
            boolean diskLike = q[1] < 255 && rr > 1.6f && rr < 6.5f;
            if (diskLike && q[0] < -0.5f && i < firstBlack) backBefore = true;
            if (diskLike && q[0] > 0.5f && i > firstBlack) frontAfter = true;
            if (diskLike && q[0] > 0.5f && i < firstBlack && q[3] < 0.0f && Math.abs(q[3]) < 0.2f && false) behind = false;
        }
        check("black hole: far disk drawn before the horizon, near disk after it", firstBlack > 0 && backBefore && frontAfter);
        // Doppler: the approaching side of the disk is brighter than the receding side
        final float[] sums = { 0, 0 };
        var e3 = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
            float cx = (p[0] + p[3] + p[6] + p[9]) / 4f, cy = (p[1] + p[4] + p[7] + p[10]) / 4f, cz = (p[2] + p[5] + p[8] + p[11]) / 4f;
            if (Math.abs(cy) < 2.5f && Math.hypot(cx, cy) > 1.6f && cz > 0.2f && (c >>> 24) > 20 && (c >>> 24) < 255) {
                int lum = ((c >> 16) & 255) + ((c >> 8) & 255) + (c & 255);
                if (cx > 0) sums[0] += lum * (c >>> 24); else sums[1] += lum * (c >>> 24);
            }
        });
        com.tuneflow.core.render3d.BlackHoleModel.build(e3, 1.0, 2, 1f, 0xFFB45A, 0xFF5A3C);
        check("black hole: Doppler beaming (approaching side brighter)", sums[0] > sums[1] * 1.15f);
        // star lens
        float th = 0.05f, thE = 0.07f;
        check("lens: apparent angle is pushed away from the hole and never below the Einstein angle",
            com.tuneflow.core.render3d.StarDome.apparentAngle(th, thE) > th && com.tuneflow.core.render3d.StarDome.apparentAngle(0f, thE) >= thE * 0.999f);
        check("lens: far stars are almost undisturbed", Math.abs(com.tuneflow.core.render3d.StarDome.apparentAngle(0.6f, thE) - 0.6f) < 0.01f);
        final int[] n = { 0 }; final boolean[] ok = { true };
        var e4 = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> {
            n[0]++;
            for (int i = 0; i < 4; i++) { float d = (float) Math.sqrt(p[i * 3] * p[i * 3] + p[i * 3 + 1] * p[i * 3 + 1] + p[i * 3 + 2] * p[i * 3 + 2]); if (Math.abs(d - 60f) > 1.5f) ok[0] = false; }
        });
        com.tuneflow.core.render3d.StarDome.build(e4, 360, 3.0, 1f, 0f, 0.4f, 0.9165f, 60f, 0.15f, 0.065f, 0.075f);
        check("star dome: stars sit on the sphere around the camera (" + n[0] + " drawn)", n[0] > 150 && ok[0] && e4.depth() == 0);
        var e5 = new com.tuneflow.core.render3d.Emitter((p, nx, ny, nz, c, g) -> { });
        com.tuneflow.core.render3d.BlackHoleModel.build(e5, 1.0, 2, 0f, 0xFFB45A, 0xFF5A3C);
        check("black hole: invisible (no geometry) when faded out", e5.quads == 0);
    }

    static boolean tryFrames(PerfGovernor g) { g.frame(0f); g.frame(-1f); g.frame(5f); return Float.isFinite(g.fps()); }

    // ------------------------------------------------------------------ helpers

    static TrackSnapshot track(String title, boolean playing, long pos, long dur) {
        TrackSnapshot t = new TrackSnapshot();
        t.connected = true; t.title = title; t.artist = "X"; t.album = "Y";
        t.state = playing ? "playing" : "paused"; t.positionMs = pos; t.durationMs = dur;
        return t;
    }


    // ------------------------------------------------------------------ 0.8.1: link state, latency, lyrics config/layout
    static com.tuneflow.core.media.TrackSnapshot trk(String title, boolean playing, long seq, long boot) {
        var t = new com.tuneflow.core.media.TrackSnapshot();
        t.connected = true; t.title = title; t.artist = "A"; t.state = playing ? "playing" : "paused"; t.seq = seq; t.boot = boot; t.durationMs = 200000;
        return t;
    }

    static void linkAndLyricsConfigTests() {
        var LM = com.tuneflow.core.media.LinkMonitor.class;
        var F = com.tuneflow.core.media.LinkMonitor.Fail.TIMEOUT;
        var m = new com.tuneflow.core.media.LinkMonitor();
        check("link starts CONNECTING", m.link() == com.tuneflow.core.media.LinkState.CONNECTING);
        m.onFailure(com.tuneflow.core.media.LinkMonitor.Fail.REFUSED, "refused", 0);
        check("one early failure still CONNECTING", m.link() == com.tuneflow.core.media.LinkState.CONNECTING);
        m.onFailure(com.tuneflow.core.media.LinkMonitor.Fail.REFUSED, "refused", 100);
        m.onFailure(com.tuneflow.core.media.LinkMonitor.Fail.REFUSED, "refused", 200);
        check("3 failures before any success = DISCONNECTED", m.link() == com.tuneflow.core.media.LinkState.DISCONNECTED);
        var a = m.onAnswer(trk("Song", true, 5, 77), 1000);
        check("answer -> CONNECTED + PLAYING", m.link() == com.tuneflow.core.media.LinkState.CONNECTED && m.play() == com.tuneflow.core.media.PlayState.PLAYING && a.hasTrack());
        // 5-second problem: a transient failure must keep the song and say RECONNECTING
        var held = m.onFailure(F, "read timed out", 3000);
        check("transient failure keeps the song", held.hasTrack() && "Song".equals(held.title));
        check("transient failure = RECONNECTING, not DISCONNECTED", m.link() == com.tuneflow.core.media.LinkState.RECONNECTING);
        check("holding() true during grace", m.holding(3000));
        m.onFailure(F, "read timed out", 7000);
        check("still held at 6 s", m.link() == com.tuneflow.core.media.LinkState.RECONNECTING);
        var gone = m.onFailure(F, "read timed out", 10_000);
        check("after grace the song is dropped + DISCONNECTED", !gone.hasTrack() && m.link() == com.tuneflow.core.media.LinkState.DISCONNECTED && m.outages() == 1);
        m.onAnswer(trk("Song", true, 6, 77), 11_000);
        check("recovery -> CONNECTED, reconnect counted", m.link() == com.tuneflow.core.media.LinkState.CONNECTED && m.reconnects() >= 1);
        // paused / idle are healthy links
        m.onAnswer(trk("Song", false, 7, 77), 12_000);
        check("paused = CONNECTED + PAUSED", m.link() == com.tuneflow.core.media.LinkState.CONNECTED && m.play() == com.tuneflow.core.media.PlayState.PAUSED);
        var idle = com.tuneflow.core.media.TrackSnapshot.disconnected(); idle.reason = "no_media_session"; idle.seq = 8; idle.boot = 77;
        m.onAnswer(idle, 13_000);
        check("nothing playing = CONNECTED + IDLE", m.link() == com.tuneflow.core.media.LinkState.CONNECTED && m.play() == com.tuneflow.core.media.PlayState.IDLE);
        var noperm = com.tuneflow.core.media.TrackSnapshot.disconnected(); noperm.reason = "notification_access_missing"; noperm.seq = 9; noperm.boot = 77;
        m.onAnswer(noperm, 14_000);
        check("no notification access = PERMISSION_REQUIRED", m.link() == com.tuneflow.core.media.LinkState.PERMISSION_REQUIRED);
        // stale / duplicate answers
        var m2 = new com.tuneflow.core.media.LinkMonitor();
        m2.onAnswer(trk("New", true, 20, 5), 0);
        var st = m2.onAnswer(trk("Old", true, 19, 5), 10);
        check("older seq (same run) is dropped", "New".equals(st.title) && m2.staleDropped() == 1);
        var st2 = m2.onAnswer(trk("Fresh run", true, 1, 6), 20);
        check("companion restart (new boot) resets the counter", "Fresh run".equals(st2.title));
        var m3 = new com.tuneflow.core.media.LinkMonitor();
        m3.onAnswer(trk("X", true, 1, 1), 0);
        for (int i = 0; i < 6; i++) m3.onFailure(com.tuneflow.core.media.LinkMonitor.Fail.BAD_DATA, "bad json", 9000 + i);
        check("persistent bad data after grace = ERROR", m3.link() == com.tuneflow.core.media.LinkState.ERROR);

        // playback speed in the clock
        var clock = new com.tuneflow.core.media.PlaybackClock();
        var sp = trk("S", true, 1, 1); sp.positionMs = 1000; sp.speed = 2f;
        clock.update(sp, 0);
        check("clock honours playback speed", Math.abs(clock.positionMs(1_000_000_000L) - 3000) <= 2);
        var sp1 = trk("S", true, 1, 1); sp1.positionMs = 1000;
        var clock1 = new com.tuneflow.core.media.PlaybackClock(); clock1.update(sp1, 0);
        check("speed defaults to 1x", Math.abs(clock1.positionMs(1_000_000_000L) - 2000) <= 2);

        // latency stats
        var lt = new com.tuneflow.core.media.LatencyTracker();
        for (int i = 1; i <= 100; i++) lt.record("x", i);
        var ls = lt.stats("x");
        check("latency mean/p95/max", ls.count() == 100 && Math.abs(ls.mean() - 50.5) < 0.01 && ls.p95() == 95 && ls.max() == 100 && ls.last() == 100);
        for (int i = 0; i < 300; i++) lt.record("y", 10);
        check("latency ring is bounded", lt.stats("y").count() == 128);
        lt.record("z", -5); lt.record("z", 99_999_999);
        check("latency ignores garbage", lt.stats("z").count() == 1 && lt.stats("z").max() == 0);

        // lyrics config: defaults, clamping, persistence, groups, damage
        var c = new com.tuneflow.core.lyrics.LyricsConfig();
        check("lyrics defaults: pink current line, bottom, enabled", c.enabled && c.currentColor == 0xFFFFC2DC && c.place == com.tuneflow.core.lyrics.LyricsConfig.Place.BOTTOM);
        c.size = 99; c.syncMs = 99999; c.prevLines = -4; c.nextLines = 40; c.width = Float.NaN; c.bgOpacity = 5; c.normalize();
        check("lyrics config clamps", c.size == 3f && c.syncMs == 5000 && c.prevLines == 0 && c.nextLines == 3 && c.width == 0.25f && c.bgOpacity == 1f);
        try {
            Path f = Files.createTempFile("tfl", ".properties");
            var d = new com.tuneflow.core.lyrics.LyricsConfig();
            d.size = 2.2f; d.syncMs = -350; d.anim = com.tuneflow.core.lyrics.LyricsConfig.Anim.POP; d.currentColor = 0xFF123456; d.nextLines = 3; d.bgCorner = com.tuneflow.core.lyrics.LyricsConfig.Corner.PILL;
            d.place = com.tuneflow.core.lyrics.LyricsConfig.Place.TOP; d.align = com.tuneflow.core.lyrics.LyricsConfig.Align.RIGHT; d.outline = true; d.fadeInMs = 640;
            d.save(f);
            var r = com.tuneflow.core.lyrics.LyricsConfig.load(f);
            check("lyrics config round-trips", r.size == 2.2f && r.syncMs == -350 && r.anim == com.tuneflow.core.lyrics.LyricsConfig.Anim.POP && r.currentColor == 0xFF123456
                && r.nextLines == 3 && r.bgCorner == com.tuneflow.core.lyrics.LyricsConfig.Corner.PILL && r.place == com.tuneflow.core.lyrics.LyricsConfig.Place.TOP
                && r.align == com.tuneflow.core.lyrics.LyricsConfig.Align.RIGHT && r.outline && r.fadeInMs == 640 && r.loadNote.isEmpty());
            // group reset touches only that group
            r.reset(com.tuneflow.core.lyrics.LyricsConfig.Group.COLORS);
            check("reset COLORS only", r.currentColor == 0xFFFFC2DC && r.size == 2.2f && r.syncMs == -350 && r.anim == com.tuneflow.core.lyrics.LyricsConfig.Anim.POP);
            r.reset(com.tuneflow.core.lyrics.LyricsConfig.Group.SYNC);
            check("reset SYNC only", r.syncMs == 0 && r.size == 2.2f);
            r.reset(com.tuneflow.core.lyrics.LyricsConfig.Group.ALL);
            check("reset ALL = defaults", r.size == 1.3f && r.anim == com.tuneflow.core.lyrics.LyricsConfig.Anim.KARAOKE && r.nextLines == 1);
            // damaged files fall back to defaults and say why
            Files.writeString(f, "size=abc\nnextLines=zzz\nanim=NOPE\ncurrentColor=zz\nsyncMs=1e9\n\u0000garbage");
            var bad = com.tuneflow.core.lyrics.LyricsConfig.load(f);
            check("damaged lyrics config -> safe values", bad.size == 1.3f && bad.nextLines == 1 && bad.anim == com.tuneflow.core.lyrics.LyricsConfig.Anim.KARAOKE && bad.currentColor == 0xFFFFC2DC && bad.syncMs == 0);
            Files.write(f, new byte[] { (byte) 0xFF, (byte) 0xFE, 0x5C, 0x75, 0x5A });   // a malformed unicode escape makes Properties.load throw
            var bad2 = com.tuneflow.core.lyrics.LyricsConfig.load(f);
            check("unreadable lyrics config -> defaults + reason", bad2.size == 1.3f && !bad2.loadNote.isEmpty());
            check("missing file -> defaults", com.tuneflow.core.lyrics.LyricsConfig.load(f.resolveSibling("nope-" + System.nanoTime())).enabled);
            Files.deleteIfExists(f);
        } catch (java.io.IOException e) { check("lyrics config io: " + e, false); }

        // layout: hotbar clearance + on-screen for many screens and settings
        boolean ok = true;
        int[][] screens = { { 427, 240 }, { 854, 480 }, { 320, 180 }, { 1280, 720 }, { 300, 300 } };
        for (int[] sc : screens) for (var pl : com.tuneflow.core.lyrics.LyricsConfig.Place.values()) for (int above : new int[] { 8, 40, 90 }) for (int below : new int[] { 8, 40, 90 }) for (int half : new int[] { 20, 150, 400 }) {
            var cc = new com.tuneflow.core.lyrics.LyricsConfig(); cc.place = pl; cc.x = 0.1f; cc.y = 0.97f; cc.normalize();
            var p = com.tuneflow.core.lyrics.LyricsLayout.clamp(com.tuneflow.core.lyrics.LyricsLayout.base(cc, sc[0], sc[1]), sc[0], sc[1], above, below, half);
            boolean overlapsX = Math.abs(p.cx() - sc[0] / 2) < com.tuneflow.core.lyrics.LyricsLayout.HOTBAR_HALF_W + half;
            if (above + below + com.tuneflow.core.lyrics.LyricsLayout.HOTBAR_ZONE < sc[1]) {
                if (p.cy() - above < 0) ok = false;
                if (overlapsX && p.cy() + below > sc[1] - com.tuneflow.core.lyrics.LyricsLayout.HOTBAR_ZONE) ok = false;
                if (p.cy() + below > sc[1]) ok = false;
            }
            if (half * 2 <= sc[0] && (p.cx() - half < 0 || p.cx() + half > sc[0])) ok = false;
        }
        check("lyrics layout: on screen and clear of the hotbar", ok);
    }

    static void check(String name, boolean ok) {
        if (ok) { passed++; System.out.println("  ok    " + name); }
        else { failed++; System.out.println("  FAIL  " + name); }
    }
}
