/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.message;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.Executor;

/** Serializes one chat's sends while sharing the application's worker pool. */
final class SerialExecutor implements Executor {
    private final Executor delegate;
    private final Queue<Runnable> tasks=new ArrayDeque<>();
    private Runnable active;
    SerialExecutor(Executor delegate) { this.delegate=delegate; }
    @Override public synchronized void execute(Runnable command) {
        tasks.add(() -> { try { command.run(); } finally { scheduleNext(); } });
        if(active==null)scheduleNext();
    }
    private synchronized void scheduleNext() {
        active=tasks.poll();
        if(active!=null)delegate.execute(active);
    }
}
