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
    private long generation;

    public static DownloadManager getInstance() {
        if (instance == null) instance = new DownloadManager();
        return instance;
    }

    public PublishSubject<ProgressData> subscribeForProgress() {
        return progressSubscribe;
    }

    public void downloadFile(Attachment attachment, AccountJid accountJid, Context context) {
        if (attachment == null || attachment.getUniqueId() == null || accountJid == null) return;

        if (isDownloading) {
            progressSubscribe.onNext(new ProgressData(0, "Downloading already started", false, attachment.getUniqueId()));
            return;
        }

        attachmentId = attachment.getUniqueId();
        long requestGeneration = ++generation;
        isDownloading = true;

        // check space
        if (attachment.getFileSize() != null && attachment.getFileSize() >= getAvailableSpace(context)) {
            Log.d(LOG_TAG, "Not enough space for downloading");
            progressSubscribe.onNext(new ProgressData(0, "Not enough space for downloading", false, attachmentId));
            isDownloading = false;
            return;
        }

        Intent intent = new Intent(context, DownloadService.class);
        intent.putExtra(DownloadService.KEY_RECEIVER, new DownloadReceiver(new Handler(), attachmentId, requestGeneration));
        intent.putExtra(DownloadService.KEY_ATTACHMENT_ID, attachment.getUniqueId());
        intent.putExtra(DownloadService.KEY_ACCOUNT_JID, (Parcelable) accountJid);
        intent.putExtra(DownloadService.KEY_FILE_NAME, attachment.getTitle());
        intent.putExtra(DownloadService.KEY_URL, attachment.getFileUrl());
        intent.putExtra(DownloadService.KEY_FILE_SIZE, attachment.getFileSize());
        if (!com.xabber.android.utils.Utils.startForegroundServiceSafely(context, intent)) {
            isDownloading = false;
            progressSubscribe.onNext(new ProgressData(0, "Open xabber-ng to start this download", false, attachmentId));
        }
        return;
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
                    int currentProgress = resultData.getInt(DownloadService.KEY_PROGRESS);
                    progressSubscribe.onNext(new ProgressData(currentProgress, null, false, requestedAttachmentId));
                    break;
                case DownloadService.ERROR_CODE:
                    String error = resultData.getString(DownloadService.KEY_ERROR);
                    progressSubscribe.onNext(new ProgressData(0, error, false, requestedAttachmentId));
                    isDownloading = false;
                    break;
                case DownloadService.COMPLETE_CODE:
                    progressSubscribe.onNext(new ProgressData(100, null, true, requestedAttachmentId));
                    isDownloading = false;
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
