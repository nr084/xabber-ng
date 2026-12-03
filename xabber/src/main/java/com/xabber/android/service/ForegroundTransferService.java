package com.xabber.android.service;

import android.app.Service;
import android.content.Intent;
import android.os.IBinder;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/** User-initiated, finite file transfers; never used for the persistent XMPP connection. */
abstract class ForegroundTransferService extends Service {
    private final int notificationId;
    private final String workerName;
    private ExecutorService worker;

    ForegroundTransferService(String name, int notificationId) {
        this.notificationId = notificationId;
        this.workerName = name;
    }

    @Override public void onCreate() {
        super.onCreate();
        worker = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, workerName));
        ServiceNotifications.startTransferForeground(this, notificationId);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        try {
            worker.execute(() -> {
                try {
                    onHandleIntent(intent);
                } finally {
                    stopSelfResult(startId);
                }
            });
        } catch (RejectedExecutionException stopped) {
            stopSelf(startId);
        }
        return START_NOT_STICKY;
    }

    protected abstract void onHandleIntent(Intent intent);

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onTimeout(int startId, int foregroundServiceType) {
        // Android 15+ bounds dataSync FGS runtime. onDestroy cancels the active I/O.
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        if (worker != null) worker.shutdownNow();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }
}
