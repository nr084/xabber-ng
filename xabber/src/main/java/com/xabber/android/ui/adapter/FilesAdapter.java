package com.xabber.android.ui.adapter;

import androidx.recyclerview.widget.RecyclerView;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.filedownload.DownloadManager;
import com.xabber.android.data.filedownload.FileCategory;

import org.apache.commons.io.FileUtils;

import io.realm.RealmList;
import rx.functions.Action1;
import rx.subscriptions.CompositeSubscription;

public class FilesAdapter extends RecyclerView.Adapter<FilesAdapter.FileViewHolder> {

    private RealmList<Attachment> items;
    private FileListListener listener;

    public interface FileListListener {
        void onFileClick(int position);
        void onFileLongClick(Attachment attachment, View caller);
        void onDownloadCancel();
        void onDownloadError(String error);
    }

    public FilesAdapter(RealmList<Attachment> items, FileListListener listener) {
        this.items = items;
        this.listener = listener;
    }

    @Override
    public FileViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_file_message, parent, false);
        return new FileViewHolder(view);
    }

    @Override
    public void onBindViewHolder(final FileViewHolder holder, final int position) {
        Attachment attachment = items.get(position);

        holder.attachmentId = attachment.getUniqueId();

        // set file icon
        FileCategory category = FileCategory.determineFileCategory(attachment.getMimeType());
        String title = attachment.getTitle();
        holder.audio = category == FileCategory.audio || (title != null && title.endsWith(".m4a"));
        holder.audioAvailable = attachment.getFilePath() != null;
        boolean voice = holder.audio && title != null && title.startsWith("voice-") && title.endsWith(".m4a");
        holder.tvFileName.setText(voice ? holder.itemView.getResources().getString(R.string.ng_voice_message) : title);
        Long size = attachment.getFileSize();
        holder.tvFileSize.setVisibility(size == null ? View.GONE : View.VISIBLE);
        holder.tvFileSize.setText(size == null ? null : FileUtils.byteCountToDisplaySize(size));
        holder.ivFileIcon.setImageResource(attachment.getFilePath() != null
                ? (holder.audio ? R.drawable.ng_play_audio : getFileIconByCategory(category))
                : R.drawable.ic_download);

        holder.itemView.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int currentPosition = holder.getBindingAdapterPosition();
                if (currentPosition != RecyclerView.NO_POSITION && currentPosition < items.size()) {
                    listener.onFileClick(currentPosition);
                }
            }
        });

        holder.itemView.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                int currentPosition = holder.getBindingAdapterPosition();
                if (currentPosition != RecyclerView.NO_POSITION && currentPosition < items.size()) {
                    listener.onFileLongClick(items.get(currentPosition), v);
                }
                return true;
            }
        });

        holder.ivCancelDownload.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                listener.onDownloadCancel();
            }
        });

        holder.restoreProgress();
    }

    @Override public void onViewAttachedToWindow(FileViewHolder holder) {
        super.onViewAttachedToWindow(holder);
        holder.subscribeForDownloadProgress();
    }

    @Override public void onViewDetachedFromWindow(FileViewHolder holder) {
        holder.unsubscribeAll();
        super.onViewDetachedFromWindow(holder);
    }

    @Override public void onViewRecycled(FileViewHolder holder) {
        holder.unsubscribeAll();
        super.onViewRecycled(holder);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    private int getFileIconByCategory(FileCategory category) {
        switch (category) {
            case image:
                return R.drawable.ic_image;
            case audio:
                return R.drawable.ic_audio;
            case video:
                return R.drawable.ic_video;
            case document:
                return R.drawable.ic_document;
            case pdf:
                return R.drawable.ic_pdf;
            case table:
                return R.drawable.ic_table;
            case presentation:
                return R.drawable.ic_presentation;
            case archive:
                return R.drawable.ic_archive;
            default:
                return R.drawable.ic_file;
        }
    }

    class FileViewHolder extends RecyclerView.ViewHolder {

        private CompositeSubscription subscriptions = new CompositeSubscription();
        String attachmentId;
        boolean audio;
        boolean audioAvailable;

        final TextView tvFileName;
        final TextView tvFileSize;
        final ImageView ivFileIcon;
        final ProgressBar progressBar;
        final ImageButton ivCancelDownload;

        public FileViewHolder(View itemView) {
            super(itemView);
            tvFileName = itemView.findViewById(R.id.tvFileName);
            tvFileSize = itemView.findViewById(R.id.tvFileSize);
            ivFileIcon = itemView.findViewById(R.id.ivFileIcon);
            progressBar = itemView.findViewById(R.id.progressBar);
            ivCancelDownload = itemView.findViewById(R.id.ivCancelDownload);
        }

        public void unsubscribeAll() {
            subscriptions.clear();
        }

        private void restoreProgress() {
            DownloadManager.ProgressData active = DownloadManager.getInstance().activeProgress(attachmentId);
            if (active == null) {
                updateAudioIcon();
                showProgress(false);
            }
            else setUpProgress(active);
        }

        public void subscribeForDownloadProgress() {
            subscriptions.clear();
            subscriptions.add(DownloadManager.getInstance().subscribeForProgress()
                .doOnNext(new Action1<DownloadManager.ProgressData>() {
                    @Override
                    public void call(DownloadManager.ProgressData progressData) {
                        setUpProgress(progressData);
                    }
                }).subscribe());
            restoreProgress();
        }

        private void setUpProgress(DownloadManager.ProgressData progressData) {
            if (progressData != null && java.util.Objects.equals(progressData.getAttachmentId(), attachmentId)) {
                if (progressData.isCompleted()) {
                    audioAvailable = true;
                    updateAudioIcon();
                    showProgress(false);
                } else if (progressData.getError() != null) {
                    showProgress(false);
                    updateAudioIcon();
                    listener.onDownloadError(progressData.getError());
                } else {
                    progressBar.setProgress(progressData.getProgress());
                    showProgress(true);
                }
            }
        }

        private void updateAudioIcon() {
            if (!audio) {
                ivFileIcon.setContentDescription(null);
                return;
            }
            boolean failed = !audioAvailable && DownloadManager.getInstance().hasFailed(attachmentId);
            ivFileIcon.setImageResource(audioAvailable ? R.drawable.ng_play_audio
                    : failed ? R.drawable.ng_audio_error : R.drawable.ic_download);
            ivFileIcon.setContentDescription(failed ? itemView.getResources().getString(R.string.ng_retry_audio) : null);
        }

        private void showProgress(boolean show) {
            if (show) {
                progressBar.setVisibility(View.VISIBLE);
                ivCancelDownload.setVisibility(View.VISIBLE);
                ivFileIcon.setVisibility(View.GONE);
            } else {
                progressBar.setVisibility(View.GONE);
                ivCancelDownload.setVisibility(View.GONE);
                ivFileIcon.setVisibility(View.VISIBLE);
            }
        }

    }

}
