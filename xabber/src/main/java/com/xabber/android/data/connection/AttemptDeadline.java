package com.xabber.android.data.connection;

/** Covers DNS, transport negotiation and login, including time asleep. */
final class AttemptDeadline {
    private AttemptDeadline() {}

    static boolean expired(long start, long now, boolean running, boolean cancelled, boolean online) {
        return running && !cancelled && !online && now - start >= 60_000L;
    }
}
