package com.xabber.android.data.log;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;
import com.xabber.android.R;
import java.io.File;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

public class FileLogCleanupTest {
    @Test public void activeLogCanBeClearedAfterSwitchingRecordingOff() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        String key = context.getString(R.string.debug_file_log_key);
        assumeTrue(!prefs.getBoolean(key, false) && LogManager.getLogFiles().length == 0);
        boolean hadPreference = prefs.contains(key);
        try {
            prefs.edit().putBoolean(key, true).commit();
            LogManager.getInstance().onSettingsChanged();
            FileLog.d("QA", "sample");
            for (int i = 0; i < 50 && LogManager.getLogFiles().length == 0; i++) Thread.sleep(100);
            assertEquals(1, LogManager.getLogFiles().length);
            File current = LogManager.getLogFiles()[0];
            File previous = new File(current.getParentFile(), "qa-old.txt");
            assertTrue(previous.createNewFile());
            assertTrue(LogManager.clearLogs());
            assertFalse(previous.exists());
            assertTrue(current.exists());
            prefs.edit().putBoolean(key, false).commit();
            LogManager.getInstance().onSettingsChanged();
            assertTrue(LogManager.clearLogs());
            assertTrue(LogManager.clearLogs());
            assertEquals(0, LogManager.getLogFiles().length);
            prefs.edit().putBoolean(key, true).commit();
            LogManager.getInstance().onSettingsChanged();
            FileLog.d("QA", "resumed");
            for (int i = 0; i < 50 && LogManager.getLogFiles().length == 0; i++) Thread.sleep(100);
            assertEquals(1, LogManager.getLogFiles().length);
        } finally {
            if (hadPreference) prefs.edit().putBoolean(key, false).commit();
            else prefs.edit().remove(key).commit();
            LogManager.getInstance().onSettingsChanged();
            LogManager.clearLogs();
        }
    }
}
