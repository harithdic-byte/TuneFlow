package com.tuneflow.companion;

import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.core.media.PollPlanner;
import com.tuneflow.core.media.TrackSnapshot;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Offline latency benchmark of the mod <-> companion transport over REAL loopback sockets, using the REAL
 * BridgeHttp / StateHub (companion) and the REAL BridgeApi / PollPlanner (mod).
 *   BEFORE = the 0.7.x protocol: a server that answers every request at once and closes (no seq, no long-poll),
 *            polled by the old schedule (1000 ms interval, 1500 ms retry).
 *   AFTER  = protocol 2: keep-alive + long-poll + push, polled by PollPlanner.
 * It measures the TRANSPORT only. Binder / MediaSession time on a real Android device is NOT included.
 */
public class ProtoBench {
    static volatile String title = "T0";
    static volatile boolean playing = true;
    static final StateHub HUB = new StateHub();
    static final AtomicInteger accepts = new AtomicInteger(), requests = new AtomicInteger();
    static final AtomicLong controlAt = new AtomicLong();

    static String json(long seq, boolean withSeq) {
        return "{\"connected\":true," + (withSeq ? "\"seq\":" + seq + "," : "") + "\"title\":\"" + title + "\",\"artist\":\"A\",\"album\":\"B\","
            + "\"packageName\":\"com.spotify.music\",\"state\":\"" + (playing ? "playing" : "paused") + "\",\"positionMs\":1000,\"durationMs\":200000}";
    }

    static final BridgeHttp.Backend BACKEND = new BridgeHttp.Backend() {
        public String nowPlayingJson(long seq) { return json(seq, true); }
        public byte[] art(String k) { return new byte[0]; }
        public byte[] cover(String k) { return new byte[0]; }
        public boolean control(String a) { controlAt.set(System.nanoTime()); requests.incrementAndGet(); title = "C" + System.nanoTime(); HUB.bump(); return true; }
        public String pingJson() { return "{\"ok\":true}"; }
        public void onRequest(String r, boolean self) { requests.incrementAndGet(); }
    };

    // ---- the OLD server behaviour (0.7.x): immediate answer, Connection: close, no seq
    static void legacyServe(Socket s) {
        try (Socket sock = s) {
            BufferedReader r = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII));
            String line = r.readLine(); if (line == null) return;
            for (String h = r.readLine(); h != null && !h.isEmpty(); h = r.readLine()) { }
            requests.incrementAndGet();
            String path = line.split(" ")[1];
            String body;
            if (path.startsWith("/control")) { controlAt.set(System.nanoTime()); title = "C" + System.nanoTime(); body = "{\"ok\":true}"; }
            else body = json(0, false);
            byte[] b = body.getBytes(StandardCharsets.UTF_8);
            sock.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: application/json\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes());
            sock.getOutputStream().write(b); sock.getOutputStream().flush();
            sock.shutdownOutput();
            try { while (sock.getInputStream().read() >= 0) { } } catch (Exception ignored) { }
        } catch (Exception ignored) { }
    }

    static final List<Socket> OPEN = Collections.synchronizedList(new ArrayList<>());
    /** A restarting companion process drops every connection; closing only the listener would keep old long-polls alive. */
    static void stop(ServerSocket ss) throws Exception { ss.close(); synchronized (OPEN) { for (Socket x : OPEN) try { x.close(); } catch (Exception ignored) { } OPEN.clear(); } HUB.bump(); }

    static ServerSocket server(boolean legacy) throws Exception {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        for (int i = 0; ; i++) { try { ss.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), 38765), 16); break; } catch (BindException e) { if (i > 40) throw e; Thread.sleep(250); } }
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try { Socket s = ss.accept(); OPEN.add(s); accepts.incrementAndGet(); Thread h = new Thread(() -> { if (legacy) legacyServe(s); else BridgeHttp.serve(s, BACKEND, HUB); }); h.setDaemon(true); h.start(); }
                catch (Exception e) { break; }
            }
        });
        t.setDaemon(true); t.start();
        return ss;
    }

    /** Same loop as TuneFlowRuntime.poll(): `legacyClock` reproduces the old fixed 1000 / 1500 ms schedule. */
    static class Poller extends Thread {
        final boolean legacySchedule; volatile boolean run = true; volatile String seen = ""; volatile long seenAt, connectedAt;
        final PollPlanner planner = new PollPlanner();
        Poller(boolean legacySchedule) { this.legacySchedule = legacySchedule; setDaemon(true); }
        public void run() {
            while (run) {
                long delay;
                TrackSnapshot t = BridgeApi.readNowPlaying(legacySchedule ? 0 : planner.waitMs(BridgeApi.pushCapable(), false));
                boolean ok = BridgeApi.lastRequestOk();
                if (legacySchedule) delay = ok ? 1000 : 1500; else delay = planner.delayAfter(ok, BridgeApi.pushCapable(), 1000);
                if (ok && connectedAt == 0) connectedAt = System.nanoTime();
                if (t.hasTrack() && !t.title.equals(seen)) { seen = t.title; seenAt = System.nanoTime(); }
                try { Thread.sleep(delay); } catch (InterruptedException e) { return; }
            }
        }
    }

    static double ms(long ns) { return ns / 1e6; }
    static String stats(List<Double> v) {
        Collections.sort(v);
        double sum = 0; for (double d : v) sum += d;
        return String.format("n=%d avg=%.1f ms  median=%.1f  p95=%.1f  max=%.1f", v.size(), sum / v.size(), v.get(v.size() / 2), v.get((int) (v.size() * 0.95)), v.get(v.size() - 1));
    }

    static void waitSeen(Poller p, String want, long timeoutMs) throws Exception { long end = System.currentTimeMillis() + timeoutMs; while (!p.seen.equals(want) && System.currentTimeMillis() < end) Thread.sleep(1); }

    static List<String> run(String label, boolean legacy) throws Exception {
        List<String> out = new ArrayList<>();
        accepts.set(0); requests.set(0);
        title = "T0"; playing = true;
        ServerSocket ss = server(legacy);
        Poller p = new Poller(legacy);
        long t0 = System.nanoTime();
        p.start();
        waitSeen(p, "T0", 5000);
        out.add(label + " | first connect + first song: " + String.format("%.0f ms", ms(p.seenAt - t0)));
        Thread.sleep(1500);

        // (1) song-change detection
        Random rnd = new Random(42);
        List<Double> det = new ArrayList<>();
        for (int i = 1; i <= 25; i++) {
            Thread.sleep(200 + rnd.nextInt(1000));
            String want = "S" + i;
            long at = System.nanoTime();
            title = want; HUB.bump();
            waitSeen(p, want, 5000);
            det.add(ms(p.seenAt - at));
        }
        out.add(label + " | song change -> visible in mod: " + stats(det));

        // (2) control: click -> executed on the phone, and click -> new state visible in the mod
        List<Double> exec = new ArrayList<>(), vis = new ArrayList<>();
        for (int i = 1; i <= 15; i++) {
            Thread.sleep(300 + rnd.nextInt(900));
            controlAt.set(0);
            String before = p.seen;
            long click = System.nanoTime();
            BridgeApi.control("next");
            long end = System.currentTimeMillis() + 4000;
            while (controlAt.get() == 0 && System.currentTimeMillis() < end) Thread.sleep(1);
            exec.add(ms(controlAt.get() - click));
            while (p.seen.equals(before) && System.currentTimeMillis() < end) Thread.sleep(1);
            vis.add(ms(p.seenAt - click));
        }
        out.add(label + " | control click -> executed by companion: " + stats(exec));
        out.add(label + " | control click -> new state visible in mod: " + stats(vis));

        // (3) idle cost for 8 s
        Thread.sleep(500);
        int a0 = accepts.get(), r0 = requests.get();
        Thread.sleep(8000);
        out.add(label + " | idle 8 s: " + (requests.get() - r0) + " requests, " + (accepts.get() - a0) + " new TCP connections");
        out.add(label + " | total TCP connections accepted in the whole run: " + accepts.get());

        // (4) reconnect after the companion restarts
        List<Double> rec = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            stop(ss); Thread.sleep(400 + rnd.nextInt(1200));
            p.connectedAt = 0;
            long up = System.nanoTime();
            ss = server(legacy);
            long end = System.currentTimeMillis() + 6000;
            while (p.connectedAt == 0 && System.currentTimeMillis() < end) Thread.sleep(1);
            rec.add(ms(p.connectedAt - up));
        }
        out.add(label + " | reconnect after companion restart: " + stats(rec));
        p.run = false; p.interrupt(); stop(ss); Thread.sleep(300);
        return out;
    }

    public static void main(String[] a) throws Exception {
        List<String> all = new ArrayList<>();
        all.addAll(run("BEFORE (poll 1000ms, Connection: close)", true));
        all.addAll(run("AFTER  (keep-alive + long-poll push)  ", false));
        System.out.println("\n===== RESULTS (loopback transport only; no Android binder time) =====");
        all.forEach(System.out::println);
        System.exit(0);
    }
}
