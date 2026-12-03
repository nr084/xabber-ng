package com.xabber.android.ui.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.os.Bundle;
import com.xabber.android.R;
import com.xabber.android.data.LocalCrashReport;

public final class CrashRecoveryLauncher extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        String report = LocalCrashReport.read(this);
        if (report == null) { openClient(); return; }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.ng_last_crash)
                .setMessage(report).setNegativeButton(android.R.string.cancel, (d, w) -> finish())
                .setNeutralButton(android.R.string.copy, null)
                .setPositiveButton(R.string.ng_retry_launch, (d, w) -> {
                    LocalCrashReport.acknowledge(this);
                    openClient();
                }).create();
        dialog.setOnCancelListener(d -> finish());
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v ->
                getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Xabber", report)));
    }

    private void openClient() {
        startActivity(new Intent(this, ContactListActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finish();
    }
}
