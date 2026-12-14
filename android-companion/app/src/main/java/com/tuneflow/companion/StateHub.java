package com.tuneflow.companion;

/**
 * Change counter shared by the media-session callbacks (writers) and the HTTP long-poll handlers (readers).
 * {@link #bump()} is called whenever anything the game shows changed; {@link #await} lets a waiting request return the
 * moment that happens instead of the game having to ask again and again. Pure Java (unit-testable off-device).
 */
final class StateHub {
    private long seq = 1;
    private boolean closed;

    synchronized long seq() { return seq; }

    synchronized long bump() { seq++; notifyAll(); return seq; }

    /** Wakes every waiter (server shutting down). */
    synchronized void close() { closed = true; notifyAll(); }

    /** Blocks until seq != since, the hub closes or maxMs elapses. Returns the current seq. */
    synchronized long await(long since, long maxMs) throws InterruptedException {
        long deadline = System.nanoTime() + maxMs * 1_000_000L;
        while (seq == since && !closed) {
            long left = (deadline - System.nanoTime()) / 1_000_000L;
            if (left <= 0) break;
            wait(left);
        }
        return seq;
    }
}
