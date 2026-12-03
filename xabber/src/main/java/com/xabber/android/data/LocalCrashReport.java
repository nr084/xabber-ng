package com.xabber.android.data;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;
import android.util.AtomicFile;
import com.xabber.android.BuildConfig;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;

public final class LocalCrashReport {
    private LocalCrashReport() {}

    private static AtomicFile file(Context context) {
        return new AtomicFile(new File(context.getNoBackupFilesDir(), "last-crash.txt"));
    }

    public static boolean diagnosticProcess(Context context) {
        String name = context.getPackageName() + ":diagnostics";
        if (Build.VERSION.SDK_INT >= 28) return name.equals(android.app.Application.getProcessName());
        ActivityManager manager = context.getSystemService(ActivityManager.class);
        for (ActivityManager.RunningAppProcessInfo process : manager.getRunningAppProcesses())
            if (process.pid == android.os.Process.myPid()) return name.equals(process.processName);
        return false;
    }

    public static void install(Context context) {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, failure) -> {
            Throwable originalFailure = failure;
            try {
                StringBuilder report = new StringBuilder("Xabber NG ").append(BuildConfig.VERSION_NAME)
                        .append(" · Android ").append(Build.VERSION.RELEASE).append(" · API ")
                        .append(Build.VERSION.SDK_INT).append(" · ").append(Build.MANUFACTURER)
                        .append(' ').append(Build.MODEL).append('\n');
                for (int cause = 0; failure != null && cause < 6; cause++) {
                    report.append(failure.getClass().getName()).append('\n');
                    StackTraceElement[] frames = failure.getStackTrace();
                    for (int i = 0; i < Math.min(frames.length, 20); i++)
                        report.append("  ").append(frames[i]).append('\n');
                    failure = failure.getCause();
                }
                AtomicFile target = file(context);
                FileOutputStream out = target.startWrite();
                try {
                    out.write(report.toString().getBytes(StandardCharsets.UTF_8));
                    target.finishWrite(out);
                } catch (Exception e) { target.failWrite(out); }
            } catch (Throwable ignored) {
                // Preserve Android's normal crash handling when the report cannot be written.
            } finally {
                if (previous != null) previous.uncaughtException(thread, originalFailure);
            }
        });
    }

    public static String read(Context context) {
        try { return new String(file(context).readFully(), StandardCharsets.UTF_8); }
        catch (java.io.IOException ignored) {}
        if (Build.VERSION.SDK_INT >= 30) {
            long seen = context.getSharedPreferences("exit-info", 0).getLong("seen", 0);
            for (ApplicationExitInfo exit : context.getSystemService(ActivityManager.class)
                    .getHistoricalProcessExitReasons(context.getPackageName(), 0, 20)) {
                if (!context.getPackageName().equals(exit.getProcessName()) || exit.getTimestamp() <= seen) continue;
                if (exit.getReason() == ApplicationExitInfo.REASON_CRASH || exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE)
                    return "Android " + Build.VERSION.RELEASE + " · " + Build.MODEL + "\n"
                            + new java.util.Date(exit.getTimestamp()) + "\n"
                            + (exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE ? "Native crash" : "Java crash")
                            + " · status " + exit.getStatus();
            }
        }
        return null;
    }

    public static void acknowledge(Context context) {
        context.getSharedPreferences("exit-info", 0).edit().putLong("seen", System.currentTimeMillis()).commit();
        file(context).delete();
    }
}
