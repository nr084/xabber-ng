package com.xabber.android.data.filedownload;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Parcelable;
import android.os.ResultReceiver;
import android.os.StatFs;
import androidx.annotation.Nullable;
import android.util.Log;

import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.entity.AccountJid;
import com.xabber.android.service.DownloadService;

import rx.subjects.PublishSubject;

public class DownloadManager {

    private static final String LOG_TAG = "DownloadManager";
    private static DownloadManager instance;

    private PublishSubject<ProgressData> progressSubscribe = PublishSubject.create();
    private boolean isDownloading;
    private String attachmentId;
    private int currentProgress;
    private final java.util.Set<String> failedAttachments = new java.util.HashSet<>();
    private long generation;

    public static DownloadManager getInstance() {
        if (instance == null) instance = new DownloadManager();
        return instance;
    }

    public PublishSubject<ProgressData> subscribeForProgress() {
        return progressSubscribe;
    }

    @Nullable public ProgressData activeProgress(String id) {
        return isDownloading && attachmentId.equals(id) ? new ProgressData(currentProgress, null, false, id) : null;
    }

    public boolean hasFailed(String id) { return failedAttachments.contains(id); }

    private void reportFailure(String id, String error) {
        failedAttachments.add(id);
        progressSubscribe.onNext(new ProgressData(0, error, false, id));
    }

    public void downloadFile(Attachment attachment, AccountJid accountJid, Context context) {
        if (attachment == null || attachment.getUniqueId() == null || accountJid == null) return;

        if (isDownloading) {
            if (!attachmentId.equals(attachment.getUniqueId())) reportFailure(attachment.getUniqueId(), "Downloading already started");
            return;
        }

        attachmentId = attachment.getUniqueId();
        failedAttachments.remove(attachmentId);
        long requestGeneration = ++generation;
        isDownloading = true;
        currentProgress = 0;

        // check space
        if (attachment.getFileSize() != null && attachment.getFileSize() >= getAvailableSpace(context)) {
            Log.d(LOG_TAG, "Not enough space for downloading");
            isDownloading = false;
            reportFailure(attachmentId, "Not enough space for downloading");
            return;
        }

        Intent intent = new Intent(context, DownloadService.class);
        intent.putExtra(DownloadService.KEY_RECEIVER, new DownloadReceiver(new Handler(), attachmentId, requestGeneration));
        intent.putExtra(DownloadService.KEY_ATTACHMENT_ID, attachment.getUniqueId());
        intent.putExtra(DownloadService.KEY_ACCOUNT_JID, (Parcelable) accountJid);
        intent.putExtra(DownloadService.KEY_FILE_NAME, attachment.getTitle());
        intent.putExtra(DownloadService.KEY_URL, attachment.getFileUrl());
        intent.putExtra(DownloadService.KEY_FILE_SIZE, attachment.getFileSize());
        intent.putExtra(DownloadService.KEY_PROTECTED, attachment.getProtectedSource() != null);
        if (!com.xabber.android.utils.Utils.startForegroundServiceSafely(context, intent)) {
            isDownloading = false;
            reportFailure(attachmentId, "Open xabber-ng to start this download");
        } else {
            progressSubscribe.onNext(new ProgressData(0, null, false, attachmentId));
        }
    }

    public void cancelDownload(Context context) {
        boolean wasDownloading = isDownloading;
        isDownloading = false;
        generation++;
        Intent intent = new Intent(context, DownloadService.class);
        context.stopService(intent);
        if (wasDownloading) {
            progressSubscribe.onNext(new ProgressData(0, "Download cancelled", false, attachmentId));
        }
    }

    private long getAvailableSpace(Context context) {
        StatFs stat = new StatFs(context.getFilesDir().getPath());
        return stat.getAvailableBytes();
    }

    private class DownloadReceiver extends ResultReceiver {
        private final String requestedAttachmentId;
        private final long requestGeneration;

        DownloadReceiver(Handler handler, String requestedAttachmentId, long requestGeneration) {
            super(handler);
            this.requestedAttachmentId = requestedAttachmentId;
            this.requestGeneration = requestGeneration;
        }

        @Override
        protected void onReceiveResult(int resultCode, Bundle resultData) {
            super.onReceiveResult(resultCode, resultData);
            if (requestGeneration != generation) return;
            switch (resultCode) {
                case DownloadService.UPDATE_PROGRESS_CODE:
                    currentProgress = resultData.getInt(DownloadService.KEY_PROGRESS);
                    progressSubscribe.onNext(new ProgressData(currentProgress, null, false, requestedAttachmentId));
                    break;
                case DownloadService.ERROR_CODE:
                    String error = resultData.getString(DownloadService.KEY_ERROR);
                    isDownloading = false;
                    reportFailure(requestedAttachmentId, error);
                    break;
                case DownloadService.COMPLETE_CODE:
                    isDownloading = false;
                    progressSubscribe.onNext(new ProgressData(100, null, true, requestedAttachmentId));
                    break;
            }
        }
    }

    public class ProgressData {
        final int progress;
        final String error;
        final boolean completed;
        final String attachmentId;

        public ProgressData(int progress, String error, boolean completed, String attachmentId) {
            this.progress = progress;
            this.error = error;
            this.completed = completed;
            this.attachmentId = attachmentId;
        }

        public int getProgress() {
            return progress;
        }

        @Nullable public String getError() {
            return error;
        }

        public boolean isCompleted() {
            return completed;
        }

        public String getAttachmentId() {
            return attachmentId;
        }
    }

}
