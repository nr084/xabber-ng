/* SPDX-License-Identifier: GPL-3.0-only */
package com.xabber.android.data.extension.filetransfer;

import android.content.Context;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.widget.Toast;

import com.xabber.android.R;
import com.xabber.android.data.Application;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.data.account.AccountManager;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.entity.UserJid;
import com.xabber.android.data.extension.muc.RoomChat;
import com.xabber.android.data.extension.omemo.OmemoSessions;
import com.xabber.android.data.extension.otr.OTRManager;
import com.xabber.android.data.extension.otr.SecurityLevel;
import com.xabber.android.data.message.MessageManager;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.service.AttachmentStorage;
import com.xabber.android.service.UploadService;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;

public final class JingleAttachmentSender {
    private JingleAttachmentSender() {}

    public static boolean permitted(AccountJid account, UserJid user) {
        return user.getJid().asEntityBareJidIfPossible() != null
                && !(MessageManager.getInstance().getChat(account, user) instanceof RoomChat)
                && !OmemoSessions.getInstance().isRequired(account, user)
                && SettingsManager.securityOtrMode(account) != SettingsManager.SecurityOtrMode.required
                && OTRManager.getInstance().getSecurityLevel(account, user) == SecurityLevel.plain;
    }

    public static void send(Context context, AccountJid account, UserJid user, List<Uri> uris) {
        Context app = context.getApplicationContext();
        List<Uri> sources = new java.util.ArrayList<>(uris);
        long policyEpoch = UploadService.policyEpoch(account, user);
        JingleFileSession.SendPolicy policy = () -> {
            if (policyEpoch != UploadService.policyEpoch(account, user) || !permitted(account, user)) {
                throw new IOException("Chat requires encrypted delivery");
            }
        };
        Application.getInstance().runInBackgroundUserRequest(() -> {
            int result = R.string.ng_direct_transfer_failed;
            try {
                policy.check();
                var item = AccountManager.getInstance().getAccount(account);
                if (item != null && item.getConnection().isAuthenticated() && item.getConnection().isSecureConnection()) {
                    var connection = item.getConnection();
                    var recipient = user.getJid().asBareJid();
                    var device = JingleFilePeer.find(connection, recipient,
                            RosterManager.getInstance().getPresences(account, recipient));
                    if (device == null) {
                        result = R.string.ng_direct_transfer_no_peer;
                    } else {
                        for (Uri source : sources) sendAttachment(app, connection, device, source, policy);
                        result = R.string.ng_direct_transfer_complete;
                    }
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (Exception failure) {
                // Show a localized message without exposing paths, addresses or provider data.
            }
            int message = result;
            Application.getInstance().runOnUiThread(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
        });
    }

    private static void sendAttachment(Context context, org.jivesoftware.smack.XMPPConnection connection,
                                       org.jxmpp.jid.FullJid device, Uri uri,
                                       JingleFileSession.SendPolicy policy) throws Exception {
        policy.check();
        var resolver = context.getContentResolver();
        String name = null;
        if ("file".equals(uri.getScheme())) {
            name = uri.getLastPathSegment();
        } else {
            try (var metadata = resolver.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (metadata != null && metadata.moveToFirst()) name = metadata.getString(0);
            }
        }
        var temporary = Files.createTempFile(context.getCacheDir().toPath(), "jingle-", ".part");
        try {
            try (var source = resolver.openInputStream(uri); var target = Files.newOutputStream(temporary)) {
                if (source == null) throw new IOException("Attachment unavailable");
                byte[] buffer = new byte[32 * 1024];
                long size = 0;
                for (int count; (count = source.read(buffer)) != -1;) {
                    size += count;
                    if (size > AttachmentStorage.MAX_ATTACHMENT_BYTES) throw new IOException("Attachment too large");
                    target.write(buffer, 0, count);
                }
            }
            JingleFileSession.send(connection, device, temporary, name, resolver.getType(uri), policy);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
