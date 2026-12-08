package com.xabber.android.data.connection;

import android.os.SystemClock;

/**
 * Information about reconnection attempts.
 *
 * @author alexander.ivanov
 */
class ReconnectionInfo {

    /**
     * Number of attempts to reconnect without success.
     */
    private int reconnectAttempts = 0;

    /**
     * Time of last reconnection.
     */
    private long lastReconnectionTimeMillis;

    public ReconnectionInfo() {
        reset();
    }

    public synchronized int getReconnectAttempts() {
        return reconnectAttempts;
    }

    public synchronized long getLastReconnectionTimeMillis() {
        return lastReconnectionTimeMillis;
    }

    public synchronized void reset() {
        reconnectAttempts = 0;
        lastReconnectionTimeMillis = SystemClock.elapsedRealtime();
    }

    synchronized void nextAttempt() {
        lastReconnectionTimeMillis = SystemClock.elapsedRealtime();
        if (reconnectAttempts < Integer.MAX_VALUE) reconnectAttempts++;
    }
}
