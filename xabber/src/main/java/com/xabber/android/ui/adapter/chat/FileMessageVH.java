package com.xabber.android.ui.adapter.chat;

import android.content.Context;
import android.graphics.drawable.Drawable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.database.messagerealm.MessageItem;
import com.xabber.android.data.extension.httpfileupload.HttpFileUploadManager;
import com.xabber.android.data.log.LogManager;
import com.xabber.android.ui.adapter.FilesAdapter;
import com.xabber.android.ui.widget.ImageGridBuilder;
import com.xabber.android.utils.Utils;

import io.realm.RealmList;
import rx.functions.Action1;
import rx.subscriptions.CompositeSubscription;

public class FileMessageVH extends MessageVH
        implements FilesAdapter.FileListListener, View.OnClickListener {

    private static final String LOG_TAG = FileMessageVH.class.getSimpleName();

    private CompositeSubscription subscriptions = new CompositeSubscription();
    private FileListener listener;

    final TextView messageFileInfo;
    final ProgressBar progressBar;
    final ImageView messageImage;
    private final Drawable previewOutline;
    private boolean framelessSticker;
    final View fileLayout;
    final RecyclerView rvFileList;
    final FrameLayout imageGridContainer;
    final ProgressBar uploadProgressBar;
    final ImageButton ivCancelUpload;

    public interface FileListener {
        void onImageClick(int messagePosition, int attachmentPosition, String messageUID);
        void onFileClick(int messagePosition, int attachmentPosition, String messageUID);
        void onFileLongClick(Attachment attachment, View caller);
        void onDownloadCancel();
        void onUploadCancel();
        void onDownloadError(String error);
    }

    public FileMessageVH(View itemView, MessageClickListener messageListener,
            MessageLongClickListener longClickListener,
            FileListener listener, int appearance) {
        super(itemView, messageListener, longClickListener, appearance);
        this.listener = listener;

        messageImage = itemView.findViewById(R.id.message_image);
        previewOutline = messageImage.getBackground();
        fileLayout = itemView.findViewById(R.id.fileLayout);
        rvFileList = itemView.findViewById(R.id.rvFileList);
        imageGridContainer = itemView.findViewById(R.id.imageGridContainer);
        imageGridContainer.setBackgroundResource(R.drawable.ng_chat_photo_outline);
        imageGridContainer.setClipToOutline(true);
        uploadProgressBar = itemView.findViewById(R.id.uploadProgressBar);
        ivCancelUpload = itemView.findViewById(R.id.ivCancelUpload);
        progressBar = itemView.findViewById(R.id.message_progress_bar);
        messageFileInfo = itemView.findViewById(R.id.message_file_info);

        if (ivCancelUpload != null) ivCancelUpload.setOnClickListener(this);
        if (messageImage != null) {
            messageImage.setOnClickListener(this);
            messageImage.setOnLongClickListener(view -> onLongClick(itemView));
        }
    }

    public void bind(MessageItem messageItem, MessagesAdapter.MessageExtraData extraData) {
        super.bind(messageItem, extraData);
        if (!extraData.spoilerVisible
                && com.xabber.android.data.message.SpoilerMessage.hint(messageItem.getOriginalStanza()) != null) {
            framelessSticker = false;
            fileLayout.setVisibility(View.GONE);
            messageImage.setVisibility(View.GONE);
            imageGridContainer.setVisibility(View.GONE);
        } else {
            setupImageOrFile(messageItem, extraData.getContext());
        }
    }

    protected void setupImageOrFile(MessageItem messageItem, Context context) {
        resetPreviewFrame();
        messageText.setOnClickListener(null);
        messageImage.setContentDescription(null);
        fileLayout.setVisibility(View.GONE);
        messageImage.setVisibility(View.GONE);
        imageGridContainer.removeAllViews();
        imageGridContainer.setVisibility(View.GONE);

        boolean inlineSticker = messageItem.isSticker() && messageItem.haveAttachments()
                && messageItem.getAttachments().size() == 1 && messageItem.getAttachments().first().isImage()
                && messageItem.getAttachments().first().getProtectedSource() == null;
        framelessSticker = inlineSticker && !messageItem.haveForwardedMessages()
                && messageItem.getReplyId() == null;
        if (framelessSticker) {
            messageBalloon.setBackground(null);
            messageImage.setBackground(null);
            messageImage.setClipToOutline(false);
            messageText.setVisibility(View.GONE);
            String label = messageItem.getText();
            messageImage.setContentDescription(label == null || label.isBlank()
                    ? context.getString(R.string.ng_sticker) : label);
        }
        int side = Math.round(132 * context.getResources().getDisplayMetrics().density);
        ((com.xabber.android.ui.widget.ChatPhotoPreview) messageImage).setPreviewBox(inlineSticker ? side : 0);
        if (inlineSticker) {
            Attachment image = messageItem.getAttachments().first();
            ImageGridBuilder.bindStickerPreview(messageImage, image.getFilePath(), image.getFileUrl(), side);
            messageImage.setVisibility(View.VISIBLE);
        } else if (messageItem.haveAttachments()) {
            var files = messageItem.getAttachments();
            if (files.size() == 1 && files.first().isImage()
                    && android.text.TextUtils.isEmpty(files.first().getFilePath())
                    && (files.first().getProtectedSource() != null
                            || !com.xabber.android.data.SettingsManager.connectionLoadImages())
                    && android.text.TextUtils.isEmpty(messageItem.getText())) {
                messageText.setText(R.string.ng_tap_to_load_photo);
                messageText.setOnClickListener(label -> onClick(messageImage));
                messageText.setVisibility(View.VISIBLE);
            }
            setUpImage(messageItem.getAttachments());
            setUpFile(messageItem.getAttachments(), context);
        } else if (messageItem.isImage()) {
            prepareImage(messageItem);
        }
    }

    private void resetPreviewFrame() {
        messageImage.setBackground(previewOutline);
        messageImage.setClipToOutline(true);
    }

    protected void setMessageContentPadding(boolean forwarded, boolean tail, boolean outgoing,
                                            boolean compactMedia, Context context) {
        // Incoming and outgoing holders install their bubble after binding the preview.
        if (framelessSticker) messageBalloon.setBackground(null);
        boolean hasPreview = messageImage.getVisibility() == View.VISIBLE
                || imageGridContainer.getVisibility() == View.VISIBLE;
        float side = compactMedia ? (hasPreview ? 4f : 3f) : 12f;
        float top = compactMedia ? (hasPreview ? 4f : 2f) : 6f;
        // The tailed drawable starts its rounded body 5 dp from the left.
        float left = tail && !forwarded && hasPreview ? Math.max(side, 9f) : side;
        if (forwarded && tail && !outgoing) left = 20f;
        float right = forwarded && tail && outgoing ? 20f : side;
        messageBalloon.setPadding(Utils.dipToPx(left, context), Utils.dipToPx(top, context),
                Utils.dipToPx(right, context), Utils.dipToPx(top, context));
    }

    private void prepareImage(MessageItem messageItem) {
        ImageGridBuilder.bindSinglePreview(messageImage, messageItem.getFilePath(), messageItem.getText(), false);
        messageImage.setVisibility(View.VISIBLE);
    }

    private void setUpImage(RealmList<Attachment> attachments) {
        final ImageGridBuilder gridBuilder = new ImageGridBuilder();

        RealmList<Attachment> imageAttachments = new RealmList<>();
        for (Attachment attachment : attachments) {
            if (attachment.isImage()) {
                imageAttachments.add(attachment);
            }
        }

        if (imageAttachments.size() > 0) {
            View imageGridView = gridBuilder.inflateView(imageGridContainer, imageAttachments.size());
            gridBuilder.bindView(imageGridView, imageAttachments, this, view -> onLongClick(itemView));

            imageGridContainer.addView(imageGridView);
            imageGridContainer.setVisibility(View.VISIBLE);
        }
    }

    private void setUpFile(RealmList<Attachment> attachments, Context context) {
        RealmList<Attachment> fileAttachments = new RealmList<>();
        for (Attachment attachment : attachments) {
            if (!attachment.isImage()) fileAttachments.add(attachment);
        }

        if (fileAttachments.size() > 0) {
            RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(context);
            rvFileList.setLayoutManager(layoutManager);
            FilesAdapter adapter = new FilesAdapter(fileAttachments, this);
            rvFileList.setAdapter(adapter);
            fileLayout.setVisibility(View.VISIBLE);
        }
    }

    /** File list Listener */

    @Override
    public void onFileClick(int attachmentPosition) {
        int messagePosition = getAdapterPosition();
        if (messagePosition == RecyclerView.NO_POSITION) {
            LogManager.w(LOG_TAG, "onClick: no position");
            return;
        }
        listener.onFileClick(messagePosition, attachmentPosition, messageId);
    }

    @Override
    public void onFileLongClick(Attachment attachment, View caller) {
        listener.onFileLongClick(attachment, caller);
    }

    @Override
    public void onDownloadCancel() {
        listener.onDownloadCancel();
    }

    @Override
    public void onDownloadError(String error) {
        listener.onDownloadError(error);
    }

    @Override
    public void onClick(View v) {
        int adapterPosition = getAdapterPosition();
        if (adapterPosition == RecyclerView.NO_POSITION) {
            LogManager.w(LOG_TAG, "onClick: no position");
            return;
        }

        if ((v.getId()) == R.id.ivImage0) {
            listener.onImageClick(adapterPosition, 0, messageId);
        }
        else if ((v.getId()) == R.id.ivImage1) {
            listener.onImageClick(adapterPosition, 1, messageId);
        }
        else if ((v.getId()) == R.id.ivImage2) {
            listener.onImageClick(adapterPosition, 2, messageId);
        }
        else if ((v.getId()) == R.id.ivImage3) {
            listener.onImageClick(adapterPosition, 3, messageId);
        }
        else if ((v.getId()) == R.id.ivImage4) {
            listener.onImageClick(adapterPosition, 4, messageId);
        }
        else if ((v.getId()) == R.id.ivImage5) {
            listener.onImageClick(adapterPosition, 5, messageId);
        }
        else if ((v.getId()) == R.id.message_image) {
            listener.onImageClick(adapterPosition, 0, messageId);
        }
        else if ((v.getId()) == R.id.ivCancelUpload) {
            listener.onUploadCancel();
        }
        else {
            super.onClick(v);
        }
    }

    /** Upload progress subscription */

    protected void subscribeForUploadProgress(final Context context) {
        subscriptions.add(HttpFileUploadManager.getInstance().subscribeForProgress()
                .doOnNext(new Action1<HttpFileUploadManager.ProgressData>() {
                    @Override
                    public void call(HttpFileUploadManager.ProgressData progressData) {
                        setUpProgress(context, progressData);
                    }
                }).subscribe());
    }

    protected void unsubscribeAll() {
        subscriptions.clear();
    }

    protected void resetUploadProgress() {
        showProgress(false);
    }

    private void setUpProgress(Context context, HttpFileUploadManager.ProgressData progressData) {
        if (progressData != null && messageId.equals(progressData.getMessageId())) {
            if (progressData.isCompleted()) {
                showProgress(false);
            } else if (progressData.getError() != null) {
                showProgress(false);
                listener.onDownloadError(progressData.getError());
            } else {
                if (uploadProgressBar != null) uploadProgressBar.setProgress(progressData.getProgress());
                if (messageFileInfo != null)
                    messageFileInfo.setText(context.getString(R.string.uploaded_files_count,
                            progressData.getProgress() + "/" + progressData.getFileCount()));
                showProgress(true);
            }
        }
    }

    private void showProgress(boolean show) {
        if (uploadProgressBar != null) uploadProgressBar.setVisibility(show ? View.VISIBLE : View.GONE);
        if (ivCancelUpload != null) ivCancelUpload.setVisibility(show ? View.VISIBLE : View.GONE);
        if (messageFileInfo != null) messageFileInfo.setVisibility(show ? View.VISIBLE : View.GONE);
    }
}
