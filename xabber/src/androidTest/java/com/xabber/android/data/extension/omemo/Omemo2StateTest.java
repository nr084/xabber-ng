// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.data.extension.omemo;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.jxmpp.jid.BareJid;
import org.jxmpp.jid.impl.JidCreate;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.IOException;
import java.util.UUID;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
public class Omemo2StateTest {
    @Test public void fullWipeErasesModernState() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        java.io.File dir = new java.io.File(target.getCacheDir(), UUID.randomUUID().toString());
        assertTrue(dir.mkdir());
        Context isolated = new android.content.ContextWrapper(target) {
            @Override public java.io.File getNoBackupFilesDir() { return dir; }
        };
        BareJid account = JidCreate.bareFrom("wipe@example.test");
        try {
            try (Omemo2StateBackend backend = new Omemo2StateBackend(isolated, account)) {
                backend.getWritableDatabase();
            }
            assertTrue(new java.io.File(dir, "omemo2-state.db").isFile());
            Omemo2StateBackend.wipe(isolated);
            Omemo2StateBackend.wipe(isolated);
            assertArrayEquals(new String[0], dir.list());
        } finally {
            Omemo2StateBackend.wipe(isolated);
            assertTrue(dir.delete());
        }
    }

    @Test public void deviceIdentitySurvivesReopening() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        com.xabber.android.data.database.RealmManager.getInstance().getNewBackgroundRealm().close();
        BareJid account = JidCreate.bareFrom(UUID.randomUUID() + "@example.test");
        byte[] key;
        try (Omemo2StateBackend first = new Omemo2StateBackend(context, account)) {
            key = omemo2.Omemo2.identityPublicKey(first, account.toString());
            assertEquals(32, key.length);
        }
        try (Omemo2StateBackend reopened = new Omemo2StateBackend(context, account)) {
            assertArrayEquals(key, omemo2.Omemo2.identityPublicKey(reopened, account.toString()));
            reopened.getWritableDatabase().delete("state", "account=?", new String[]{account.toString()});
        }
    }

    @Test public void reopenedSnapshotIsIsolatedAndRejectsStaleWrites() throws Exception {
        Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        // Normal app startup prepares the wrapping key before connecting accounts.
        com.xabber.android.data.database.RealmManager.getInstance().getNewBackgroundRealm().close();
        BareJid account = JidCreate.bareFrom(UUID.randomUUID() + "@example.test");
        BareJid other = JidCreate.bareFrom(UUID.randomUUID() + "@example.test");
        try (Omemo2StateBackend first = new Omemo2StateBackend(context, account);
             Omemo2StateBackend second = new Omemo2StateBackend(context, account);
             Omemo2StateBackend isolated = new Omemo2StateBackend(context, other)) {
            assertNull(first.load());
            first.commit(0, new byte[]{1});
            assertArrayEquals(new byte[]{1}, second.load());
            second.commit(1, new byte[]{2});
            assertThrows(IOException.class, () -> first.commit(1, new byte[]{3}));
            assertArrayEquals(new byte[]{2}, first.load());
            assertNull(isolated.load());
            first.getWritableDatabase().delete("state", "account=?", new String[]{account.toString()});
        }
    }
    @Test public void monoclesPinSurvivesReopeningAndIsAccountScoped() throws Exception {
        Context target = InstrumentationRegistry.getInstrumentation().getTargetContext();
        com.xabber.android.data.database.RealmManager.getInstance().getNewBackgroundRealm().close();
        java.io.File dir = new java.io.File(target.getCacheDir(), UUID.randomUUID().toString());
        assertTrue(dir.mkdir());
        Context isolated = new android.content.ContextWrapper(target) {
            @Override public java.io.File getNoBackupFilesDir() { return dir; }
        };
        BareJid account = JidCreate.bareFrom("first@example.test");
        BareJid other = JidCreate.bareFrom("second@example.test");
        BareJid peer = JidCreate.bareFrom("peer@example.test");
        byte[] replacement = new byte[2592];
        replacement[0] = 1;
        var original = new MonoclesPqBundle.VerifiedIdentity(new byte[32], new byte[2592]);
        var changed = new MonoclesPqBundle.VerifiedIdentity(new byte[32], replacement);
        try {
            new EncryptedOmemoStore(isolated).pinMonoclesDevice(account, peer, 42, original);
            var reopened = new EncryptedOmemoStore(isolated);
            assertTrue(reopened.hasMonoclesDevicePin(account, peer, 42, original));
            assertFalse(reopened.hasMonoclesDevicePin(account, peer, 42, changed));
            assertFalse(reopened.hasMonoclesDevicePin(account, peer, 43, original));
            reopened.pinMonoclesDevice(other, peer, 42, changed);
            assertTrue(reopened.hasMonoclesDevicePin(other, peer, 42, changed));
            assertTrue(reopened.hasMonoclesDevicePin(account, peer, 42, original));
            reopened.pinMonoclesDevice(account, peer, 42, changed);
            assertFalse(reopened.hasMonoclesDevicePin(account, peer, 42, original));
            assertTrue(reopened.hasMonoclesDevicePin(account, peer, 42, changed));
        } finally {
            new EncryptedOmemoStore(isolated).wipe();
            assertTrue(dir.delete());
        }
    }
}
