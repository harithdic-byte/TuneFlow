import com.tuneflow.client.net.BridgeApi;
import com.tuneflow.client.net.CoverLoaderAccess;
import com.tuneflow.core.media.TrackSnapshot;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/**
 * Real-socket test of the mod <-> companion link. The server here uses the same HTTP handling as the companion's
 * Bridge.handle()/send() (read all headers, write, shutdownOutput, drain). The client is the real BridgeApi.
 * It also reproduces the OLD behaviour (close without reading the request) to show why it failed.
 */
public class LinkTest {
    static int fails = 0;
    static void check(String n, boolean ok) { System.out.println((ok ? "  ok   " : "  FAIL ") + n); if (!ok) fails++; }

    static final String JSON = "{\"connected\":true,\"title\":\"Blinding Lights\",\"artist\":\"The Weeknd\",\"album\":\"After Hours\","
        + "\"packageName\":\"com.spotify.music\",\"state\":\"playing\",\"positionMs\":42000,\"durationMs\":200000,"
        + "\"artUrl\":\"/art?k=abc\",\"coverUrl\":\"/cover?k=abc\"}";

    interface Mode { void serve(Socket s) throws Exception; }

    static ServerSocket start(Mode m) throws Exception { return start(m, InetAddress.getLoopbackAddress().getHostAddress().contains(":") ? "127.0.0.1" : "127.0.0.1"); }

    static ServerSocket start(Mode m, String host) throws Exception {
        ServerSocket ss = new ServerSocket();
        ss.setReuseAddress(true);
        for (int i = 0; ; i++) {
            try { ss.bind(new InetSocketAddress(InetAddress.getByName(host), 38765), 16); break; }
            catch (BindException e) { if (i > 40) throw e; Thread.sleep(250); }
        }
        Thread t = new Thread(() -> {
            while (!ss.isClosed()) {
                try { Socket s = ss.accept(); new Thread(() -> { try { m.serve(s); } catch (Exception e) { } finally { try { s.close(); } catch (Exception e) { } } }).start(); }
                catch (Exception e) { break; }
            }
        });
        t.setDaemon(true); t.start();
        return ss;
    }

    static void send(OutputStream out, int code, String type, byte[] body) throws Exception {
        String head = "HTTP/1.1 " + code + " OK\r\nContent-Type: " + type + "\r\nContent-Length: " + body.length
            + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
        out.write(head.getBytes(StandardCharsets.US_ASCII)); out.write(body); out.flush();
    }

    static byte[] cover() { byte[] b = new byte[32 * 32 * 4]; for (int i = 0; i < 1024; i++) { b[i * 4] = (byte) 255; b[i * 4 + 1] = (byte) (i % 256); b[i * 4 + 2] = 0x40; b[i * 4 + 3] = (byte) 0xC0; } return b; }

    /** New behaviour (what the companion does now). */
    static Mode good(long delayMs) {
        return s -> {
            s.setSoTimeout(3000);
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            String line = r.readLine();
            for (String h = r.readLine(); h != null && !h.isEmpty(); h = r.readLine()) { }
            if (delayMs > 0) Thread.sleep(delayMs);
            OutputStream out = s.getOutputStream();
            if (line.contains("/cover")) send(out, 200, "application/octet-stream", cover());
            else send(out, 200, "application/json", JSON.getBytes(StandardCharsets.UTF_8));
            s.shutdownOutput();
            try { while (s.getInputStream().read() >= 0) { } } catch (Exception e) { }
        };
    }

    /** Old behaviour: read only the request line, answer, close with the headers still unread. */
    static Mode old() {
        return s -> {
            BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
            r.readLine();
            send(s.getOutputStream(), 200, "application/json", JSON.getBytes(StandardCharsets.UTF_8));
            s.close();
        };
    }

    public static void main(String[] a) throws Exception {
        System.out.println("A. no server listening");
        TrackSnapshot t = BridgeApi.readNowPlaying();
        check("reports disconnected", !t.connected);
        check("status says app not running: " + BridgeApi.status(), BridgeApi.status().contains("not running"));

        System.out.println("B. companion (new behaviour)");
        ServerSocket ss = start(good(0));
        int ok = 0;
        for (int i = 0; i < 100; i++) { TrackSnapshot x = BridgeApi.readNowPlaying(); if (x.connected && "Blinding Lights".equals(x.title)) ok++; }
        check("100/100 polls parsed correctly (" + ok + ")", ok == 100);
        t = BridgeApi.readNowPlaying();
        check("title/artist/album", "The Weeknd".equals(t.artist) && "After Hours".equals(t.album));
        check("playing + duration + position", t.isPlaying() && t.durationMs == 200000 && t.positionMs == 42000);
        check("cover url points at the raw cover: " + t.artUrl, t.artUrl.equals("http://127.0.0.1:38765/cover?k=abc"));
        int[] px = CoverLoaderAccess.load(t.artUrl);
        check("raw 32x32 cover decodes without ImageIO", px != null && px.length == 1024 && (px[5] >>> 24) == 255);
        check("status text: " + BridgeApi.status(), BridgeApi.status().startsWith("connected"));
        System.out.println("   diag:"); for (String l : BridgeApi.diagnostics()) System.out.println("     " + l);
        ss.close();

        System.out.println("C. slow companion (2.5 s, e.g. busy phone) with the new timeouts");
        ss = start(good(2500));
        long t0 = System.nanoTime(); t = BridgeApi.readNowPlaying();
        check("still connects (" + (System.nanoTime() - t0) / 1_000_000 + " ms)", t.connected);
        ss.close();

        System.out.println("D. OLD companion behaviour (close with unread request headers)");
        ss = start(old());
        int bad = 0;
        for (int i = 0; i < 200; i++) { TrackSnapshot x = BridgeApi.readNowPlaying(); if (!x.connected) bad++; }
        System.out.println("   old behaviour: " + bad + "/200 polls failed (" + BridgeApi.status() + ")");
        ss.close();
        Thread.sleep(500);
        System.out.println("E. companion bound on IPv6 ::1 only (the suspected Android failure shape): client must fall back");
        try {
            ss = start(good(0), "::1");
            int okc = 0; for (int i = 0; i < 4; i++) if (BridgeApi.readNowPlaying().connected) okc++;
            check("IPv4 refused, then IPv6 fallback connects (" + okc + "/4 ok, first poll may fail)", okc >= 3);
            check("status: " + BridgeApi.status(), BridgeApi.status().startsWith("connected"));
            ss.close();
        } catch (Exception e) { System.out.println("   (IPv6 loopback not available in this sandbox: " + e + ")"); }
        Thread.sleep(500);
        System.out.println("F. companion stopped then started again: the mod recovers by itself, no restart");
        ss = start(good(0));
        check("up", BridgeApi.readNowPlaying().connected || BridgeApi.readNowPlaying().connected);
        ss.close(); Thread.sleep(400);
        boolean down = false; for (int i = 0; i < 3; i++) if (!BridgeApi.readNowPlaying().connected) down = true;
        check("detects the companion going away (" + BridgeApi.status() + ")", down);
        ss = start(good(0));
        boolean back = false; for (int i = 0; i < 4; i++) if (BridgeApi.readNowPlaying().connected) back = true;
        check("reconnects after the companion comes back", back);
        ss.close();
        System.out.println(fails == 0 ? "LINK TEST PASSED" : "LINK TEST FAILED: " + fails);
        System.exit(fails == 0 ? 0 : 1);
    }
}
