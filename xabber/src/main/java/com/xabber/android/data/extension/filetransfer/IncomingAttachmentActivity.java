/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import android.os.Bundle;
import androidx.appcompat.app.AppCompatActivity;

/** Opens a live file offer from its notification. */
public final class IncomingAttachmentActivity extends AppCompatActivity {
    @Override protected void onCreate(Bundle state) {
        setTheme(JingleAttachmentReceiver.attachmentTheme());
        super.onCreate(state);
        if (!JingleAttachmentReceiver.open(this, getIntent().getDataString())) finish();
    }
}
