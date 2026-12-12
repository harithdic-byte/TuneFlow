package com.tuneflow.client.net;

import com.tuneflow.core.media.TrackSnapshot;

/** Smoke-test stand-in (the real one needs the JDK HttpClient + live Minecraft classes). */
public final class SpotifyService {
    public static final int PORT = 38766;
    public static final String REDIRECT = "http://127.0.0.1:38766/callback";
    public enum Status { NO_CLIENT_ID, LOGGED_OUT, WAITING_FOR_BROWSER, LOGGED_IN, ERROR }
    public static void init(java.nio.file.Path p) { }
    public static boolean loggedIn() { return false; }
    public static Status status() { return Status.NO_CLIENT_ID; }
    public static String message() { return ""; }
    public static void startLogin() { }
    public static void logout() { }
    public static TrackSnapshot read() { return null; }
    public static void control(String a) { }
}
