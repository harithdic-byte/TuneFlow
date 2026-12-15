package com.tuneflow.client.net;

import com.tuneflow.core.lyrics.*;
import com.tuneflow.core.media.TrackSnapshot;

import java.nio.file.*;
import java.util.List;

/** Offline test of LyricsService's disk cache, stale-song protection and ad skipping (no network is used). */
public class LyricsCacheTest {
    static int fails;
    static void check(String n, boolean ok) { System.out.println((ok ? "  ok   " : "  FAIL ") + n); if (!ok) fails++; }

    static TrackSnapshot t(String title, String artist) {
        TrackSnapshot s = new TrackSnapshot(); s.connected = true; s.title = title; s.artist = artist; s.album = "Al"; s.state = "playing"; s.durationMs = 200000; s.recvAt = System.currentTimeMillis();
        return s;
    }

    public static void main(String[] a) throws Exception {
        Path dir = Files.createTempDirectory("tflc");
        LyricsService.init(dir, new LyricsConfig());
        Lyrics ly = LrcParser.parse("[00:01.00]Hello\n[00:05.50]World مرحبا");
        var synced = new LyricsService.State("k1", LyricsService.Status.READY, ly, List.of(), "", "Song - Artist");
        LyricsService.writeDisk("k1", synced);
        var back = LyricsService.readDisk("k1");
        check("synced lyrics survive the disk cache", back != null && back.status() == LyricsService.Status.READY && back.synced().size() == 2
            && back.synced().get(1).timeMs() == 5500 && back.synced().get(1).text().contains("مرحبا") && "Song - Artist".equals(back.matched()));
        LyricsService.writeDisk("k2", new LyricsService.State("k2", LyricsService.Status.UNSYNCED, Lyrics.EMPTY, List.of("a", "b"), "plain", "M"));
        var p = LyricsService.readDisk("k2");
        check("plain lyrics survive the disk cache", p != null && p.status() == LyricsService.Status.UNSYNCED && p.plain().equals(List.of("a", "b")));
        LyricsService.writeDisk("k3", LyricsService.State.of("k3", LyricsService.Status.NONE, "no match"));
        check("'no lyrics' is cached too", LyricsService.readDisk("k3").status() == LyricsService.Status.NONE);
        check("unknown key -> null", LyricsService.readDisk("zzz") == null);
        // a corrupted file must not break anything
        try (var st = Files.list(dir.resolve("tuneflow-lyrics-cache"))) { for (Path f : st.toList()) Files.writeString(f, "garbage"); }
        check("corrupted cache file is ignored", LyricsService.readDisk("k1") == null);
        LyricsService.writeDisk("k1", synced);

        // cached song shows at once, without any request
        LyricsService.requestFor(t("Song", "Artist"));      // different key than k1 -> would fetch; use the exact key below
        TrackSnapshot cached = t("Cached", "Band");
        LyricsService.writeDisk(cached.key(), new LyricsService.State(cached.key(), LyricsService.Status.READY, ly, List.of(), "", "x"));
        LyricsService.requestFor(cached);
        check("cached lyrics are READY immediately (same call)", LyricsService.status() == LyricsService.Status.READY && LyricsService.state().key().equals(cached.key()));
        // changing the song clears the previous lyrics at once
        LyricsService.requestFor(t("Brand new song", "Nobody"));
        check("previous lyrics are cleared the moment the song changes", LyricsService.state().key().equals(t("Brand new song", "Nobody").key()) && LyricsService.current().isEmpty());
        // ads and no-track: no lookup, idle
        LyricsService.requestFor(t("Advertisement", ""));
        check("advertisement is not looked up", LyricsService.status() == LyricsService.Status.IDLE);
        LyricsService.requestFor(TrackSnapshot.disconnected());
        check("no track -> IDLE", LyricsService.status() == LyricsService.Status.IDLE);
        int n = LyricsService.clearCache();
        check("clear cache removes files (" + n + ")", n >= 3 && LyricsService.readDisk("k1") == null);
        System.out.println(fails == 0 ? "LYRICS CACHE TEST PASSED" : "FAILED " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
