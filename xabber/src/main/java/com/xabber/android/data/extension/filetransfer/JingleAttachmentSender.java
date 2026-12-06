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
import com.xabber.android.data.log.LogManager;
import com.xabber.android.data.roster.RosterManager;
import com.xabber.android.service.AttachmentStorage;
import com.xabber.android.service.UploadService;

import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeoutException;

public final class JingleAttachmentSender {
    private JingleAttachmentSender() {}

    public static boolean permitted(AccountJid account, UserJid user) {
        SecurityLevel otr = OTRManager.getInstance().getSecurityLevel(account, user);
        return user.getJid().asEntityBareJidIfPossible() != null
                && !(MessageManager.getInstance().getChat(account, user) instanceof RoomChat)
                && !OmemoSessions.getInstance().isRequired(account, user)
                && SettingsManager.securityOtrMode(account) != SettingsManager.SecurityOtrMode.required
                && (otr == SecurityLevel.plain || otr == SecurityLevel.finished);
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
                if (item == null || !item.getConnection().isAuthenticated() || !item.getConnection().isSecureConnection()) {
                    result = R.string.ng_direct_transfer_connection;
                } else {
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
                Throwable cause = failure instanceof ExecutionException && failure.getCause() != null
                        ? failure.getCause() : failure;
                // Exception messages can contain file paths, addresses, or stanza payloads.
                LogManager.w(JingleAttachmentSender.class, "Direct file transfer failed: " + cause.getClass().getSimpleName());
                if (cause instanceof AttachmentSizeException) {
                    result = R.string.ng_direct_transfer_size;
                } else if (cause instanceof AttachmentReadException) {
                    result = R.string.ng_direct_transfer_source;
                } else if (cause instanceof TimeoutException
                        || cause instanceof org.jivesoftware.smack.SmackException.NoResponseException) {
                    result = R.string.ng_direct_transfer_wait;
                } else if (cause instanceof JingleFileSession.OfferEndedException) {
                    result = R.string.ng_direct_transfer_declined;
                } else if (cause instanceof org.jivesoftware.smack.XMPPException.XMPPErrorException) {
                    result = R.string.ng_direct_transfer_rejected;
                } else if (!permitted(account, user)) {
                    result = R.string.ng_direct_transfer_chat_unavailable;
                }
            }
            int message = result;
            Application.getInstance().runOnUiThread(() -> Toast.makeText(app, message, Toast.LENGTH_LONG).show());
        });
    }

    private static final class AttachmentSizeException extends IOException {}

    private static final class AttachmentReadException extends IOException {
        AttachmentReadException(Exception cause) { super(cause); }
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
                if (metadata != null && metadata.moveToFirst() && metadata.getColumnCount() > 0) {
                    name = metadata.getString(0);
                }
            } catch (IllegalArgumentException | UnsupportedOperationException unavailable) {
                name = uri.getLastPathSegment();
            } catch (SecurityException unavailable) {
                throw new AttachmentReadException(unavailable);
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
                    if (size > AttachmentStorage.MAX_ATTACHMENT_BYTES) throw new AttachmentSizeException();
                    target.write(buffer, 0, count);
                }
            } catch (AttachmentSizeException limit) {
                throw limit;
            } catch (IOException | SecurityException unavailable) {
                throw new AttachmentReadException(unavailable);
            }
            JingleFileSession.send(connection, device, temporary, name, resolver.getType(uri), policy);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
