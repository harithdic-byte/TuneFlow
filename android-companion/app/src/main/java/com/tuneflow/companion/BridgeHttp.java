package com.tuneflow.companion;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * Minimal HTTP/1.1 server loop for the loopback bridge. Pure Java so it is tested off-device.
 *  - persistent connections (keep-alive): the game connects once instead of once per second;
 *  - long-poll: GET /now-playing?since=N&amp;wait=MS holds the reply until the state changes (push latency = a few ms);
 *  - all slow work (album art, binder calls) happens elsewhere; handlers only read cached state.
 */
final class BridgeHttp {
    interface Backend {
        /** JSON of the current state, embedding the given change counter as "seq". Must be fast (cached state only). */
        String nowPlayingJson(long seq);
        byte[] art(String key);
        byte[] cover(String key);
        boolean control(String action);
        String pingJson();
        void onRequest(String remote, boolean selfTest);
    }

    static final long MAX_WAIT_MS = 8000;
    static final int IDLE_TIMEOUT_MS = 30_000;

    private BridgeHttp() {}

    static void serve(Socket s, Backend b, StateHub hub) {
        try (Socket sock = s) {
            sock.setTcpNoDelay(true);
            sock.setSoTimeout(IDLE_TIMEOUT_MS);
            BufferedReader r = new BufferedReader(new InputStreamReader(sock.getInputStream(), StandardCharsets.US_ASCII));
            OutputStream out = sock.getOutputStream();
            while (true) {
                String line = r.readLine();           // idle timeout / client closed -> leave the loop
                if (line == null || line.isEmpty()) { if (line == null) return; else continue; }
                boolean self = false, close = false;
                for (String h = r.readLine(); h != null && !h.isEmpty(); h = r.readLine()) {
                    String lh = h.toLowerCase();
                    if (lh.startsWith("x-tuneflow-self")) self = true;
                    if (lh.startsWith("connection:") && lh.contains("close")) close = true;
                }
                String[] parts = line.split(" ");
                if (parts.length > 2 && parts[2].equals("HTTP/1.0")) close = true;
                b.onRequest(String.valueOf(sock.getRemoteSocketAddress()), self);
                String target = parts.length > 1 ? parts[1] : "/";
                String path = target, query = "";
                int q = target.indexOf('?');
                if (q >= 0) { path = target.substring(0, q); query = target.substring(q + 1); }
                switch (path) {
                    case "/now-playing" -> {
                        String since = param(query, "since");
                        if (!since.isEmpty()) {
                            long sinceSeq = parseLong(since, -1), wait = Math.min(MAX_WAIT_MS, Math.max(0, parseLong(param(query, "wait"), 0)));
                            if (wait > 0) {
                                try { hub.await(sinceSeq, wait); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                            }
                        }
                        send(out, 200, "application/json", b.nowPlayingJson(hub.seq()).getBytes(StandardCharsets.UTF_8), close);
                    }
                    case "/art" -> {
                        byte[] png = b.art(param(query, "k"));
                        if (png.length == 0) send(out, 404, "text/plain", "no art".getBytes(StandardCharsets.UTF_8), close);
                        else send(out, 200, "image/png", png, close);
                    }
                    case "/cover" -> {
                        byte[] raw = b.cover(param(query, "k"));
                        if (raw.length == 0) send(out, 404, "text/plain", "no cover".getBytes(StandardCharsets.UTF_8), close);
                        else send(out, 200, "application/octet-stream", raw, close);
                    }
                    case "/control" -> {
                        boolean ok = b.control(param(query, "action"));
                        send(out, ok ? 200 : 409, "application/json", ("{\"ok\":" + ok + "}").getBytes(StandardCharsets.UTF_8), close);
                    }
                    case "/", "/ping" -> send(out, 200, "application/json", b.pingJson().getBytes(StandardCharsets.UTF_8), close);
                    default -> send(out, 404, "text/plain", "not found".getBytes(StandardCharsets.UTF_8), close);
                }
                if (close) {
                    try { sock.shutdownOutput(); } catch (Exception ignored) { }
                    try { sock.setSoTimeout(1500); while (sock.getInputStream().read() >= 0) { /* drain until the client closes */ } } catch (Exception ignored) { }
                    return;
                }
            }
        } catch (Exception ignored) { /* client went away: nothing to clean up, the socket is closed by try-with-resources */ }
    }

    private static void send(OutputStream out, int code, String type, byte[] body, boolean close) throws Exception {
        String head = "HTTP/1.1 " + code + (code == 200 ? " OK" : " Error") + "\r\nContent-Type: " + type
            + "\r\nContent-Length: " + body.length + "\r\nCache-Control: no-store\r\nAccess-Control-Allow-Origin: *\r\nConnection: "
            + (close ? "close" : "keep-alive") + "\r\n" + (close ? "" : "Keep-Alive: timeout=30\r\n") + "\r\n";
        byte[] h = head.getBytes(StandardCharsets.US_ASCII);
        byte[] all = new byte[h.length + body.length];          // one write: no Nagle / delayed-ack stall between header and body
        System.arraycopy(h, 0, all, 0, h.length);
        System.arraycopy(body, 0, all, h.length, body.length);
        out.write(all);
        out.flush();
    }

    static String param(String query, String key) {
        for (String kv : query.split("&")) {
            int e = kv.indexOf('=');
            if (e > 0 && kv.substring(0, e).equals(key)) {
                try { return URLDecoder.decode(kv.substring(e + 1), "UTF-8"); } catch (Exception ex) { return ""; }
            }
        }
        return "";
    }

    private static long parseLong(String s, long def) { try { return Long.parseLong(s.trim()); } catch (Exception e) { return def; } }
}
