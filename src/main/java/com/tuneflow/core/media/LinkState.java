package com.tuneflow.core.media;

/** State of the technical link to the Android companion. Independent of what is playing ({@link PlayState}). */
public enum LinkState {
    DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, PERMISSION_REQUIRED, ERROR
}
