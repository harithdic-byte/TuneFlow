package com.tuneflow.core.media;

/** What the music source is doing. A paused or idle source is still a healthy, CONNECTED link. */
public enum PlayState {
    IDLE, PLAYING, PAUSED
}
