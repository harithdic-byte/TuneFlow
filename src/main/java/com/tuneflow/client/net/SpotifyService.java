package com.tuneflow.client.net;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tuneflow.client.TuneFlowRuntime;
import com.tuneflow.core.media.TrackSnapshot;
import com.tuneflow.core.spotify.Pkce;
import com.tuneflow.core.spotify.SpotifyJson;
import net.minecraft.client.MinecraftClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Spotify Web API integration using OAuth 2.0 Authorization Code + PKCE.
 * - Only the public Client ID is used. There is NO client secret anywhere.
 * - Redirect URI: http://127.0.0.1:38766/callback (must be registered in the Spotify dashboard).
 * - Tokens are stored in config/tuneflow-spotify.json (refresh token; treat that file like a password).
 * - Reading the current track works with any account; play/pause/next/previous need Spotify Premium.
 * All network work happens off the render thread and every failure is turned into a status message.
 */
public final class SpotifyService {
    private static final Logger LOG = LoggerFactory.getLogger("TuneFlow/Spotify");
    public static final int PORT = 38766;
    public static final String REDIRECT = "http://127.0.0.1:" + PORT + "/callback";
    private static final String SCOPES = "user-read-playback-state user-read-currently-playing user-modify-playback-state";

    public enum Status { NO_CLIENT_ID, LOGGED_OUT, WAITING_FOR_BROWSER, LOGGED_IN, ERROR }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TuneFlow-Spotify"); t.setDaemon(true); return t;
    });

    private static Path tokenFile;
    private static volatile SpotifyJson.Token token;
    private static volatile Status status = Status.LOGGED_OUT;
    private static volatile String message = "";
    private static volatile String lastAuthUrl = "";
    private static volatile long backoffUntil;
    private static volatile boolean lastPlaying;
    private static volatile ServerSocket server;

    private SpotifyService() {}

    // ------------------------------------------------------------------ state

    public static void init(Path configDir) {
        tokenFile = configDir.resolve("tuneflow-spotify.json");
        try {
            if (Files.exists(tokenFile)) {
                JsonObject o = JsonParser.parseString(Files.readString(tokenFile)).getAsJsonObject();
                SpotifyJson.Token t = new SpotifyJson.Token();
                t.access = o.has("access") ? o.get("access").getAsString() : "";
                t.refresh = o.has("refresh") ? o.get("refresh").getAsString() : null;
                t.expiresAtMs = o.has("expiresAt") ? o.get("expiresAt").getAsLong() : 0;
                if (t.refresh != null && !t.refresh.isEmpty()) { token = t; status = Status.LOGGED_IN; }
            }
        } catch (Exception e) {
            LOG.warn("Could not read Spotify tokens: {}", e.toString());
        }
    }

    public static boolean loggedIn() { return status == Status.LOGGED_IN && token != null; }
    public static Status status() {
        if (status != Status.LOGGED_IN && status != Status.WAITING_FOR_BROWSER && clientId().isEmpty()) return Status.NO_CLIENT_ID;
        return status;
    }
    public static String message() { return message; }
    public static String lastAuthUrl() { return lastAuthUrl; }
    public static boolean lastKnownPlaying() { return lastPlaying; }

    private static String clientId() { return TuneFlowRuntime.settings.spotifyClientId == null ? "" : TuneFlowRuntime.settings.spotifyClientId.trim(); }

    // ------------------------------------------------------------------ login (PKCE)

    public static void startLogin() {
        String cid = clientId();
        if (cid.isEmpty()) { status = Status.NO_CLIENT_ID; message = "Set your Client ID first: /tuneflow spotify clientid <id>"; return; }
        closeServer();
        final String verifier = Pkce.newVerifier();
        final String state = Pkce.newState();
        final String url = "https://accounts.spotify.com/authorize?response_type=code"
            + "&client_id=" + enc(cid) + "&scope=" + enc(SCOPES) + "&redirect_uri=" + enc(REDIRECT)
            + "&code_challenge_method=S256&code_challenge=" + enc(Pkce.challenge(verifier)) + "&state=" + enc(state);
        lastAuthUrl = url;
        status = Status.WAITING_FOR_BROWSER;
        message = "Approve TuneFlow in your browser (link copied to clipboard).";
        IO.execute(() -> awaitCallback(cid, verifier, state));
        MinecraftClient mc = MinecraftClient.getInstance();
        mc.execute(() -> {
            try { mc.keyboard.setClipboard(url); } catch (Throwable ignored) { }
            try { net.minecraft.util.Util.getOperatingSystem().open(URI.create(url)); } catch (Throwable ignored) { }
        });
    }

    private static void awaitCallback(String cid, String verifier, String state) {
        try (ServerSocket ss = new ServerSocket(PORT, 1, InetAddress.getLoopbackAddress())) {
            server = ss;
            ss.setSoTimeout(180_000);
            try (Socket s = ss.accept()) {
                s.setSoTimeout(5000);
                BufferedReader r = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.US_ASCII));
                String line = r.readLine();
                Map<String, String> q = parseQuery(line);
                boolean ok = state.equals(q.get("state")) && q.get("code") != null && q.get("error") == null;
                String body = "<html><body style='font-family:sans-serif;background:#0b1118;color:#e8f0f6;text-align:center;padding-top:80px'>"
                    + (ok ? "<h2>TuneFlow connected to Spotify</h2><p>You can close this tab and return to Minecraft.</p>"
                           : "<h2>Login was not completed</h2><p>Return to Minecraft and try again.</p>") + "</body></html>";
                byte[] b = body.getBytes(StandardCharsets.UTF_8);
                s.getOutputStream().write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: " + b.length + "\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
                s.getOutputStream().write(b);
                s.getOutputStream().flush();
                if (!ok) { status = Status.ERROR; message = q.get("error") != null ? "Spotify said: " + q.get("error") : "Login cancelled or state mismatch."; return; }
                exchange(cid, "grant_type=authorization_code&code=" + enc(q.get("code")) + "&redirect_uri=" + enc(REDIRECT)
                    + "&client_id=" + enc(cid) + "&code_verifier=" + enc(verifier), null);
            }
        } catch (java.net.SocketTimeoutException e) {
            if (status == Status.WAITING_FOR_BROWSER) { status = Status.LOGGED_OUT; message = "Login timed out."; }
        } catch (IOException e) {
            status = Status.ERROR; message = "Could not listen on port " + PORT + " (" + e.getMessage() + ")";
        } finally {
            server = null;
        }
    }

    private static void closeServer() {
        ServerSocket s = server;
        if (s != null) try { s.close(); } catch (IOException ignored) { }
    }

    static Map<String, String> parseQuery(String requestLine) {
        Map<String, String> m = new HashMap<>();
        if (requestLine == null) return m;
        int a = requestLine.indexOf('?');
        int b = requestLine.indexOf(' ', a < 0 ? 0 : a);
        if (a < 0 || b < 0) return m;
        for (String kv : requestLine.substring(a + 1, b).split("&")) {
            int e = kv.indexOf('=');
            if (e > 0) m.put(URLDecoder.decode(kv.substring(0, e), StandardCharsets.UTF_8), URLDecoder.decode(kv.substring(e + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static boolean exchange(String cid, String form, String prevRefresh) {
        try {
            HttpRequest rq = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
                .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            HttpResponse<String> rs = HTTP.send(rq, HttpResponse.BodyHandlers.ofString());
            SpotifyJson.Token t = rs.statusCode() == 200 ? SpotifyJson.parseToken(rs.body(), System.currentTimeMillis(), prevRefresh) : null;
            if (t == null) {
                if (rs.statusCode() == 400 && prevRefresh != null) { logoutInternal("Session expired, please log in again."); }
                else { status = Status.ERROR; message = "Token request failed (HTTP " + rs.statusCode() + "). Check the Client ID and redirect URI."; }
                return false;
            }
            token = t; status = Status.LOGGED_IN; message = "Connected.";
            save(t);
            return true;
        } catch (Exception e) {
            status = Status.ERROR; message = "Network error: " + e.getClass().getSimpleName();
            return false;
        }
    }

    private static boolean ensureToken() {
        SpotifyJson.Token t = token;
        if (t == null) return false;
        if (System.currentTimeMillis() < t.expiresAtMs) return true;
        return exchange(clientId(), "grant_type=refresh_token&refresh_token=" + enc(t.refresh) + "&client_id=" + enc(clientId()), t.refresh);
    }

    public static void logout() { closeServer(); logoutInternal("Logged out."); }

    private static void logoutInternal(String msg) {
        token = null; status = Status.LOGGED_OUT; message = msg;
        try { if (tokenFile != null) Files.deleteIfExists(tokenFile); } catch (IOException ignored) { }
    }

    private static void save(SpotifyJson.Token t) {
        if (tokenFile == null) return;
        try {
            JsonObject o = new JsonObject();
            o.addProperty("access", t.access); o.addProperty("refresh", t.refresh); o.addProperty("expiresAt", t.expiresAtMs);
            Files.createDirectories(tokenFile.getParent());
            Files.writeString(tokenFile, o.toString());
            try { Files.setPosixFilePermissions(tokenFile, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
        } catch (IOException e) {
            LOG.warn("Could not save Spotify tokens: {}", e.toString());
        }
    }

    // ------------------------------------------------------------------ now playing

    /** Blocking; call from the poller thread. Returns null when Spotify cannot be read right now (caller falls back). */
    public static TrackSnapshot read() {
        if (!loggedIn() || System.currentTimeMillis() < backoffUntil || !ensureToken()) return null;
        try {
            HttpRequest rq = HttpRequest.newBuilder(URI.create("https://api.spotify.com/v1/me/player/currently-playing?additional_types=track"))
                .timeout(Duration.ofSeconds(6)).header("Authorization", "Bearer " + token.access).GET().build();
            HttpResponse<String> rs = HTTP.send(rq, HttpResponse.BodyHandlers.ofString());
            int code = rs.statusCode();
            if (code == 204) { lastPlaying = false; TrackSnapshot idle = new TrackSnapshot(); idle.connected = true; return idle; }
            if (code == 429) { backoffUntil = System.currentTimeMillis() + retryAfterMs(rs); return null; }
            if (code == 401) { token.expiresAtMs = 0; return null; }
            if (code == 403) { message = "Spotify refused (403): add your account in the app's User Management, or re-login."; return null; }
            if (code != 200) return null;
            TrackSnapshot t = SpotifyJson.parsePlayer(rs.body(), System.currentTimeMillis());
            if (t == null) { TrackSnapshot idle = new TrackSnapshot(); idle.connected = true; lastPlaying = false; return idle; }
            lastPlaying = t.isPlaying();
            return t;
        } catch (Exception e) {
            return null;
        }
    }

    private static long retryAfterMs(HttpResponse<?> rs) {
        try { return Math.max(1, Integer.parseInt(rs.headers().firstValue("Retry-After").orElse("5"))) * 1000L; } catch (NumberFormatException e) { return 5000; }
    }

    // ------------------------------------------------------------------ control (Premium)

    public static void control(String action) {
        if (!loggedIn() || action == null) return;
        IO.execute(() -> {
            if (!ensureToken()) return;
            String method, path;
            switch (action) {
                case "play" -> { method = "PUT"; path = "play"; }
                case "pause" -> { method = "PUT"; path = "pause"; }
                case "play_pause" -> { method = "PUT"; path = lastPlaying ? "pause" : "play"; }
                case "next" -> { method = "POST"; path = "next"; }
                case "previous" -> { method = "POST"; path = "previous"; }
                default -> { return; }
            }
            try {
                HttpRequest rq = HttpRequest.newBuilder(URI.create("https://api.spotify.com/v1/me/player/" + path))
                    .timeout(Duration.ofSeconds(6)).header("Authorization", "Bearer " + token.access)
                    .method(method, HttpRequest.BodyPublishers.noBody()).build();
                HttpResponse<String> rs = HTTP.send(rq, HttpResponse.BodyHandlers.ofString());
                int code = rs.statusCode();
                if (code == 403) message = "Controlling playback needs Spotify Premium.";
                else if (code == 404) message = "No active Spotify device: open Spotify on a device and play something.";
                else if (code >= 200 && code < 300) { message = "Connected."; if (path.equals("play")) lastPlaying = true; if (path.equals("pause")) lastPlaying = false; }
                else message = "Spotify control failed (HTTP " + code + ").";
            } catch (Exception e) {
                message = "Spotify control failed: " + e.getClass().getSimpleName();
            }
        });
    }

    private static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }
}
