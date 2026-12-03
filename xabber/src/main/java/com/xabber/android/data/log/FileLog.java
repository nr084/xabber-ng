/*
 * This is the source code of Telegram for Android v. 3.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2016.
 */

package com.xabber.android.data.log;

import android.os.Build;

import com.xabber.android.BuildConfig;
import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.time.FastDateFormat;
import com.xabber.android.ui.helper.BatteryHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Locale;

class FileLog {
    private OutputStreamWriter streamWriter = null;
    private FastDateFormat dateFormat = null;
    private DispatchQueue logQueue = null;
    private File currentFile = null;
    private static final int LOG_FILE_MAX_SIZE = 8000000; // 8mb
    private static final int LOG_FILE_MAX_COUNT = 16;
    private static volatile FileLog Instance = null;
    public static FileLog getInstance() {
        FileLog localInstance = Instance;
        if (localInstance == null) {
            synchronized (FileLog.class) {
                localInstance = Instance;
                if (localInstance == null) {
                    Instance = localInstance = new FileLog();
                }
            }
        }
        return localInstance;
    }

    public FileLog() {
        dateFormat = FastDateFormat.getInstance("yyyy-MM-dd_HH-mm-ss", Locale.US);
        try {
            logQueue = new DispatchQueue("logQueue");

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private File createLogFile() {
        File newLogFile = null;
        String appName = Application.getInstance().getString(R.string.application_title_full).replaceAll("\\s+","");
        try {
            File sdCard = Application.getInstance().getApplicationContext().getExternalFilesDir(null);
            if (sdCard == null) {
                return null;
            }
            File dir = new File(sdCard.getAbsolutePath() + "/logs");
            dir.mkdirs();
            newLogFile = new File(dir, appName + "_" + BuildConfig.VERSION_NAME
                    + "_" + dateFormat.format(System.currentTimeMillis()) + ".txt");
        } catch (Exception e) {
            e.printStackTrace();
        }
        try {
            if (streamWriter != null) {
                streamWriter.flush();
                streamWriter.close();
            }
            String name = newLogFile.getName();
            for (int suffix = 1; !newLogFile.createNewFile(); suffix++)
                newLogFile = new File(newLogFile.getParentFile(), name.substring(0, name.length() - 4)
                        + "_" + suffix + ".txt");
            FileOutputStream stream = new FileOutputStream(newLogFile);
            streamWriter = new OutputStreamWriter(stream);
            streamWriter.write("-----start log " + dateFormat.format(System.currentTimeMillis())
                    + " " + appName
                    + " " + BuildConfig.VERSION_NAME
                    + " Android " + Build.VERSION.RELEASE
                    + " SDK " + Build.VERSION.SDK_INT
                    + " Battery optimization: " + BatteryHelper.isOptimizingBattery()
                    +  "-----\n");
            streamWriter.flush();
        } catch (Exception e) {
            e.printStackTrace();
        }
        // delete log files if need
        deleteRedundantFiles();
        return newLogFile;
    }

    /*
        Controls list of log files. Allow only 6 log-files. Each no more than 8 mb size.
     */
    private void controlFileSize() {
        // create new file if current file is too large
        if (currentFile != null) {
            if (currentFile.length() >= LOG_FILE_MAX_SIZE) {
                File newFile = createLogFile();
                if (newFile != null) {
                    currentFile = newFile;
                }
            }
        }
    }

    private void deleteRedundantFiles() {
        // delete old files if it's more than 6
        File sdCard = Application.getInstance().getApplicationContext().getExternalFilesDir(null);
        if (sdCard == null) {
            return;
        }
        File dir = new File(sdCard.getAbsolutePath() + "/logs");
        File[] files = dir.listFiles();

        if (files != null && files.length > LOG_FILE_MAX_COUNT) {
            Arrays.sort(files, new Comparator<File>(){
                public int compare(File f1, File f2) {
                    return Long.valueOf(f1.lastModified()).compareTo(f2.lastModified());
                }
            });
            for (int i = 0; i < files.length - LOG_FILE_MAX_COUNT; i++) {
                files[i].delete();
            }
        }
    }

    private static void write(String level, String tag, String message) {
        FileLog log = getInstance();
        synchronized (log) {
            if (!LogManager.isFileLogEnabled()) return;
            long generation = log.generation;
            log.logQueue.postRunnable(() -> {
                synchronized (log) {
                    if (generation != log.generation || !LogManager.isFileLogEnabled()) return;
                    if (log.currentFile == null) log.currentFile = log.createLogFile();
                    else log.controlFileSize();
                    if (log.streamWriter == null) return;
                    try {
                        log.streamWriter.write(log.dateFormat.format(System.currentTimeMillis())
                                + " " + level + "/" + tag + ": " + message + "\n");
                        log.streamWriter.flush();
                    } catch (java.io.IOException error) {
                        error.printStackTrace();
                    }
                }
            });
        }
    }

    private long generation;

    static void stopWriting() {
        FileLog log = Instance;
        if (log == null) return;
        synchronized (log) {
            log.generation++;
            if (log.streamWriter != null) {
                try { log.streamWriter.close(); }
                catch (java.io.IOException error) { error.printStackTrace(); }
            }
            log.streamWriter = null;
            log.currentFile = null;
        }
    }

    static void e(String tag, String message, Throwable error) {
        write("E", tag, message + "\n" + android.util.Log.getStackTraceString(error));
    }

    static void e(String tag, String message) { write("E", tag, message); }
    static void e(String tag, Throwable error) { write("E", tag, android.util.Log.getStackTraceString(error)); }
    static void d(String tag, String message) { write("D", tag, message); }
    static void w(String tag, String message) { write("W", tag, message); }

    static boolean cleanupLogs() {
        FileLog log = getInstance();
        synchronized (log) {
            File root = Application.getInstance().getExternalFilesDir(null);
            if (root == null) return false;
            File dir = new File(root, "logs");
            if (!dir.exists()) return true;
            File[] files = dir.listFiles();
            if (files == null) return false;
            boolean cleared = true;
            for (File file : files) {
                if (file.isFile() && !file.equals(log.currentFile) && !file.delete() && file.exists())
                    cleared = false;
            }
            return cleared;
        }
    }
}