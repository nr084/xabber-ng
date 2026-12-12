/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.ui.activity;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.widget.CheckBox;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry;
import androidx.test.runner.lifecycle.Stage;

import com.xabber.android.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

@RunWith(AndroidJUnit4.class)
public class FirstLaunchInstrumentedTest {
    private final Instrumentation instrumentation = InstrumentationRegistry.getInstrumentation();

    @Test
    public void launcherOpensXmppAccountFormWithMandatoryTls() {
        Context target = instrumentation.getTargetContext();
        Intent launch = target.getPackageManager().getLaunchIntentForPackage(target.getPackageName());
        assertNotNull(launch);
        org.junit.Assert.assertEquals("Xabber NG", launch.resolveActivityInfo(
                target.getPackageManager(), 0).loadLabel(target.getPackageManager()).toString());
        // The launcher runs in the diagnostics process and starts the client activity itself.
        target.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));

        TutorialActivity tutorial = waitForResumed(TutorialActivity.class);
        AccountAddActivity account = null;
        try {
            instrumentation.runOnMainSync(() ->
                    assertTrue(tutorial.findViewById(R.id.ng_add_account).performClick()));
            account = waitForResumed(AccountAddActivity.class);
            AccountAddActivity form = account;
            instrumentation.runOnMainSync(() -> {
                assertTrue(form.findViewById(R.id.account_user_name).isShown());
                assertTrue(form.findViewById(R.id.account_password).isShown());
                CheckBox tls = form.findViewById(R.id.chkRequireTLS);
                assertTrue(tls.isChecked());
                assertFalse(tls.isEnabled());
            });
        } finally {
            if (account != null) {
                instrumentation.runOnMainSync(account::finish);
            }
            instrumentation.runOnMainSync(tutorial::finish);
        }
    }

    private <T extends Activity> T waitForResumed(Class<T> expected) {
        long deadline = SystemClock.uptimeMillis() + 30_000;
        AtomicReference<T> resumed = new AtomicReference<>();
        while (SystemClock.uptimeMillis() < deadline) {
            instrumentation.runOnMainSync(() -> {
                for (Activity activity : ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)) {
                    if (expected.isInstance(activity)) {
                        resumed.set(expected.cast(activity));
                    }
                }
            });
            if (resumed.get() != null) {
                return resumed.get();
            }
            SystemClock.sleep(100);
        }
        fail("Timed out waiting for " + expected.getSimpleName());
        return null;
    }
}

