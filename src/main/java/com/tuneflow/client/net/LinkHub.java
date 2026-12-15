package com.tuneflow.client.net;

import com.tuneflow.core.media.LatencyTracker;
import com.tuneflow.core.media.LinkMonitor;

/** Process-wide link state and latency statistics (no Minecraft dependency, so offline tests can use it). */
public final class LinkHub {
    public static final LinkMonitor LINK = new LinkMonitor();
    public static final LatencyTracker LATENCY = new LatencyTracker();
    private LinkHub() {}
}
