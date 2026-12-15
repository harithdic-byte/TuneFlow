package com.tuneflow.companion;

import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.core.media.*;

import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Failure-path test of the whole link over REAL loopback sockets: real BridgeHttp/StateHub (companion), real BridgeApi,
 * PollPlanner and LinkMonitor (mod), driven by the same loop as TuneFlowRuntime.poll().
 * Covers the "disconnects after ~5 s" symptom (steady run), short outage (song must be kept), long outage (must say
 * DISCONNECTED, then recover), garbage replies, pause (still connected) and song-change latency.
 * Transport only: Android binder / MediaSession time is NOT included.
 */
public class OutageTest {
    static volatile String title = "Song 0";
    static volatile boolean playing = true;
    static volatile boolean garbage;
    static final StateHub HUB = new StateHub();
    static final long BOOT = System.currentTimeMillis();
    static final AtomicLong evAt = new AtomicLong(System.currentTimeMillis());
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "  ok   " : "  FAIL ") + n); if (!ok) fails++; }

    static final BridgeHttp.Backend BACKEND = new BridgeHttp.Backend() {
        public String nowPlayingJson(long seq) {
            if (garbage) return "{not json";
            return "{\"connected\":true,\"seq\":" + seq + ",\"boot\":" + BOOT + ",\"evAt\":" + evAt.get() + ",\"sentAt\":" + System.currentTimeMillis()
                + ",\"title\":\"" + title + "\",\"artist\":\"A\",\"album\":\"B\",\"packageName\":\"com.spotify.music\",\"state\":\"" + (playing ? "playing" : "paused")
                + "\",\"positionMs\":1000,\"durationMs\":200000}";
        }
        public byte[] art(String k) { return new byte[0]; }
        public byte[] cover(String k) { return new byte[0]; }
        public boolean control(String a) { return true; }
        public String pingJson() { return "{\"ok\":true}"; }
        public void onRequest(String r, boolean self) { }
    };

    static final List<Socket> OPEN = Collections.synchronizedList(new ArrayList<>());
    static ServerSocket server() throws Exception {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        for (int i = 0; ; i++) { try { ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 38765), 16); break; } catch (BindException e) { if (i > 40) throw e; Thread.sleep(250); } }
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try { Socket s = ss.accept(); OPEN.add(s); Thread h = new Thread(() -> BridgeHttp.serve(s, BACKEND, HUB)); h.setDaemon(true); h.start(); }
                catch (Exception e) { break; }
            }
        });
        t.setDaemon(true); t.start();
        return ss;
    }
    static void stop(ServerSocket ss) throws Exception { ss.close(); synchronized (OPEN) { for (Socket x : OPEN) try { x.close(); } catch (Exception ignored) { } OPEN.clear(); } HUB.bump(); }
    static void change(String t) { title = t; evAt.set(System.currentTimeMillis()); HUB.bump(); }

    static final LinkMonitor LINK = new LinkMonitor();
    static final AtomicReference<TrackSnapshot> TRACK = new AtomicReference<>(TrackSnapshot.disconnected());
    static final AtomicBoolean run = new AtomicBoolean(true);
    static final PollPlanner PLANNER = new PollPlanner();
    static final List<long[]> titleSeen = Collections.synchronizedList(new ArrayList<>());   // {nanos, titleNumber}

    /** The same steps as TuneFlowRuntime.poll(). */
    static void pollLoop() {
        while (run.get()) {
            long delay;
            try {
                TrackSnapshot raw = BridgeApi.readNowPlaying(PLANNER.waitMs(BridgeApi.pushCapable(), false));
                boolean ok = BridgeApi.lastRequestOk();
                long now = System.currentTimeMillis();
                TrackSnapshot t = ok ? LINK.onAnswer(raw, now) : LINK.onFailure(BridgeApi.lastFailKind(), BridgeApi.lastError(), now);
                delay = PLANNER.delayAfter(ok, BridgeApi.pushCapable(), 1000);
                TRACK.set(t);
            } catch (Throwable e) { delay = 1000; }
            try { Thread.sleep(delay); } catch (InterruptedException e) { return; }
        }
    }

    static void sleep(long ms) throws Exception { Thread.sleep(ms); }

    public static void main(String[] a) throws Exception {
        ServerSocket ss = server();
        Thread poller = new Thread(OutageTest::pollLoop); poller.setDaemon(true); poller.start();
        sleep(800);
        check("A0 connects and shows the song", TRACK.get().hasTrack() && LINK.link() == LinkState.CONNECTED && LINK.play() == PlayState.PLAYING);

        // A: steady run, nothing changes: the old symptom was a drop after ~5 s
        long failsBefore = LINK.failCount();
        int lost = 0;
        for (int i = 0; i < 26; i++) { sleep(500); if (!TRACK.get().hasTrack() || LINK.link() != LinkState.CONNECTED) lost++; }
        check("A  13 s idle: song and CONNECTED never lost (" + lost + " bad samples)", lost == 0);
        check("A  13 s idle: zero failed requests (" + (LINK.failCount() - failsBefore) + ")", LINK.failCount() == failsBefore);

        // B: short outage (companion process restarts in 3 s)
        stop(ss);
        int keptSong = 0, samples = 0; boolean sawReconnecting = false, sawDisc = false;
        for (int i = 0; i < 6; i++) { sleep(500); samples++; if (TRACK.get().hasTrack()) keptSong++; if (LINK.link() == LinkState.RECONNECTING) sawReconnecting = true; if (LINK.link() == LinkState.DISCONNECTED) sawDisc = true; }
        check("B  3 s outage: song kept in every sample (" + keptSong + "/" + samples + ")", keptSong == samples);
        check("B  3 s outage: state RECONNECTING, never DISCONNECTED", sawReconnecting && !sawDisc);
        ss = server();
        long t0 = System.nanoTime();
        while (LINK.link() != LinkState.CONNECTED && System.nanoTime() - t0 < 6_000_000_000L) sleep(20);
        long rec = (System.nanoTime() - t0) / 1_000_000;
        check("B  recovered automatically in " + rec + " ms", LINK.link() == LinkState.CONNECTED && TRACK.get().hasTrack() && rec < 3000);
        check("B  reconnect counted", LINK.reconnects() >= 1);

        // C: long outage
        stop(ss);
        sleep(10_500);
        check("C  11 s outage: DISCONNECTED and the stale song is gone", LINK.link() == LinkState.DISCONNECTED && !TRACK.get().hasTrack());
        check("C  outage counted", LINK.outages() >= 1);
        ss = server();
        t0 = System.nanoTime();
        while (LINK.link() != LinkState.CONNECTED && System.nanoTime() - t0 < 8_000_000_000L) sleep(20);
        check("C  recovered after a long outage in " + (System.nanoTime() - t0) / 1_000_000 + " ms", LINK.link() == LinkState.CONNECTED && TRACK.get().hasTrack());

        // D: pause keeps the link
        playing = false; HUB.bump(); sleep(300);
        check("D  paused = CONNECTED + PAUSED", LINK.link() == LinkState.CONNECTED && LINK.play() == PlayState.PAUSED && TRACK.get().hasTrack());
        sleep(6000);
        check("D  6 s paused: still CONNECTED, no failures added", LINK.link() == LinkState.CONNECTED && LINK.consecutiveFailures() == 0);
        playing = true; HUB.bump(); sleep(300);

        // E: garbage replies must not crash or drop the song immediately
        garbage = true; HUB.bump(); sleep(1500);
        check("E  garbage replies: song held, not CONNECTED-lie", TRACK.get().hasTrack() && LINK.link() != LinkState.CONNECTED);
        garbage = false; HUB.bump(); sleep(1200);
        check("E  back to normal after garbage", LINK.link() == LinkState.CONNECTED);

        // F: song-change latency (bump -> effective snapshot shows the new title) x30
        List<Long> lat = new ArrayList<>();
        for (int i = 1; i <= 30; i++) {
            String want = "Song " + i;
            long s0 = System.nanoTime();
            change(want);
            while (!want.equals(TRACK.get().title) && System.nanoTime() - s0 < 3_000_000_000L) Thread.sleep(0, 200_000);
            lat.add((System.nanoTime() - s0) / 1_000_000);
            sleep(60);
        }
        Collections.sort(lat);
        double mean = lat.stream().mapToLong(x -> x).average().orElse(0);
        long p95 = lat.get((int) Math.ceil(lat.size() * 0.95) - 1);
        System.out.println("  song change -> visible to the game: mean " + String.format("%.1f", mean) + " ms, p95 " + p95 + " ms, max " + lat.get(lat.size() - 1) + " ms (loopback transport only)");
        check("F  30 song changes: mean <= 500 ms and p95 <= 1000 ms", mean <= 500 && p95 <= 1000);
        check("F  no failed requests during changes", LINK.consecutiveFailures() == 0);

        System.out.println("link summary: " + LINK.summary(System.currentTimeMillis()));
        run.set(false); stop(ss);
        System.out.println(fails == 0 ? "OUTAGE TEST PASSED" : "OUTAGE TEST FAILED: " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
