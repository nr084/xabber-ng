package com.xabber.android.service;

import com.xabber.android.R;

import android.content.Intent;
import android.os.Bundle;
import android.os.ResultReceiver;
import androidx.annotation.Nullable;

import com.xabber.android.data.database.MessageDatabaseManager;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.data.extension.httpfileupload.ProtectedAttachmentMetadata;
import com.xabber.android.utils.SecureHttpClient;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;

import io.realm.Realm;
import okhttp3.Call;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.ResponseBody;

/** Finite user-requested downloads with bounded I/O and app-private storage. */
public class DownloadService extends ForegroundTransferService {
    public static final int UPDATE_PROGRESS_CODE = 3132;
    public static final int ERROR_CODE = 3133;
    public static final int COMPLETE_CODE = 3134;
    public static final String KEY_ATTACHMENT_ID = "attachment_id";
    public static final String KEY_RECEIVER = "receiver";
    public static final String KEY_PROGRESS = "progress";
    public static final String KEY_ACCOUNT_JID = "account_jid";
    public static final String KEY_FILE_NAME = "file_name";
    public static final String KEY_FILE_SIZE = "file_size";
    public static final String KEY_URL = "url";
    public static final String KEY_PROTECTED = "protected";
    public static final String KEY_ERROR = "error";

    private ResultReceiver receiver;
    private String attachmentId;
    private volatile boolean cancelled;
    private volatile Call activeCall;

    public DownloadService() {
        super("xabber-ng-download", 3131);
    }

    @Override protected void onHandleIntent(@Nullable Intent intent) {
        if (intent == null) return;
        receiver = intent.getParcelableExtra(KEY_RECEIVER);
        attachmentId = intent.getStringExtra(KEY_ATTACHMENT_ID);
        String fileName = intent.getStringExtra(KEY_FILE_NAME);
        long expectedBytes = intent.getLongExtra(KEY_FILE_SIZE, 0);
        String url = intent.getStringExtra(KEY_URL);
        AccountJid account = intent.getParcelableExtra(KEY_ACCOUNT_JID);
        boolean protectedRequest = intent.getBooleanExtra(KEY_PROTECTED, false);
        Path ciphertext = null;
        File destination = null;
        boolean completed = false;
        try {
            if (attachmentId == null || account == null) throw new IOException("Invalid attachment request");
            if (expectedBytes > AttachmentStorage.MAX_ATTACHMENT_BYTES) {
                throw new DownloadSizeException();
            }
            ProtectedAttachmentMetadata.Download protectedDownload = protectedRequest ? readProtectedDownload() : null;
            HttpUrl address = protectedDownload == null ? TransferPolicy.secureUrl(url) : protectedDownload.url();
            long maximum = protectedDownload == null ? AttachmentStorage.MAX_ATTACHMENT_BYTES : protectedDownload.maxDownloadBytes();
            OkHttpClient client = SecureHttpClient.getClient();
            if (client == null) throw new IOException("Cannot create a secure download connection");
            activeCall = client.newBuilder().followSslRedirects(false).build()
                    .newCall(new Request.Builder().url(address).build());
            if (cancelled) throw new IOException("Download cancelled");
            try (Response response = activeCall.execute()) {
                if (!response.isSuccessful()) throw new IOException("Download failed (HTTP " + response.code() + ")");
                ResponseBody body = response.body();
                if (body == null) throw new IOException("The download response is empty");
                if (body.contentLength() > maximum) {
                    throw new DownloadSizeException();
                }
                long total = body.contentLength() > 0 ? body.contentLength() : protectedRequest ? 0 : expectedBytes;
                File target;
                if (protectedRequest) {
                    ciphertext = Files.createTempFile(getCacheDir().toPath(), "esfs-download-", ".partial");
                    target = ciphertext.toFile();
                } else {
                    destination = AttachmentStorage.createFile(this, fileName);
                    target = destination;
                }
                long downloaded = 0;
                int lastProgress = -1;
                try (InputStream input = body.byteStream(); FileOutputStream output = new FileOutputStream(target)) {
                    byte[] buffer = new byte[32 * 1024];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException("Download cancelled");
                        downloaded += count;
                        if (downloaded > maximum) {
                            throw new DownloadSizeException();
                        }
                        output.write(buffer, 0, count);
                        int progress = total > 0 ? (int) Math.min(99, downloaded * 100L / total) : 0;
                        if (progress != lastProgress) {
                            publishProgress(progress);
                            lastProgress = progress;
                        }
                    }
                    output.flush();
                }
                if (protectedDownload != null) {
                    destination = AttachmentStorage.createFile(this, fileName);
                    protectedDownload.decrypt(ciphertext, destination.toPath(), getCacheDir().toPath());
                } else if (expectedBytes > 0 && downloaded != expectedBytes) {
                    throw new IOException("Attachment length does not match the advertised file size");
                }
                if (cancelled || Thread.currentThread().isInterrupted()) throw new IOException("Download cancelled");
                saveAttachmentPath(destination.getAbsolutePath());
                completed = true;
                publish(COMPLETE_CODE, new Bundle());
            }
        } catch (IOException | GeneralSecurityException | RuntimeException exception) {
            int message = cancelled ? R.string.attachment_download_cancelled
                    : exception instanceof DownloadSizeException ? R.string.attachment_download_size
                    : protectedRequest ? R.string.ng_protected_attachment_download_failed
                    : R.string.attachment_download_failed;
            publishError(getString(message));
        } finally {
            activeCall = null;
            if (ciphertext != null) ciphertext.toFile().delete();
            if (!completed && destination != null && destination.exists()) destination.delete();
        }
    }

    private ProtectedAttachmentMetadata.Download readProtectedDownload() throws IOException {
        try (Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm()) {
            Attachment attachment = realm.where(Attachment.class)
                    .equalTo(Attachment.Fields.UNIQUE_ID, attachmentId).findFirst();
            if (attachment != null) {
                var download = ProtectedAttachmentMetadata.prepareDownload(attachment);
                if (download != null) return download;
            }
            throw new IOException("Missing protected attachment metadata");
        }
    }

    @Override public void onDestroy() {
        cancelled = true;
        Call call = activeCall;
        if (call != null) call.cancel();
        super.onDestroy();
    }

    private void saveAttachmentPath(String path) throws IOException {
        Realm realm = MessageDatabaseManager.getInstance().getNewBackgroundRealm();
        final boolean[] saved = {false};
        try {
            realm.executeTransaction(transaction -> {
                Attachment attachment = transaction.where(Attachment.class)
                        .equalTo(Attachment.Fields.UNIQUE_ID, attachmentId).findFirst();
                if (attachment != null) {
                    attachment.setFilePath(path);
                    saved[0] = true;
                }
            });
        } finally {
            realm.close();
        }
        if (!saved[0]) throw new IOException("The attachment was removed before the download completed");
    }

    private void publishProgress(int progress) {
        Bundle result = new Bundle();
        result.putInt(KEY_PROGRESS, progress);
        publish(UPDATE_PROGRESS_CODE, result);
    }

    private static final class DownloadSizeException extends IOException {}

    private void publishError(String message) {
        Bundle result = new Bundle();
        result.putString(KEY_ERROR, message);
        publish(ERROR_CODE, result);
    }

    private void publish(int code, Bundle result) {
        if (receiver != null) receiver.send(code, result);
    }
}
