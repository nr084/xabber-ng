package com.xabber.android.ui.widget;

import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;


import com.bumptech.glide.Glide;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.bumptech.glide.RequestBuilder;
import com.bumptech.glide.load.DataSource;
import com.bumptech.glide.load.engine.GlideException;
import com.bumptech.glide.request.RequestListener;
import com.bumptech.glide.request.target.Target;
import androidx.annotation.Nullable;

import io.realm.RealmList;

public class ImageGridBuilder {

    private static final int MAX_IMAGE_IN_GRID = 5;

    public View inflateView(ViewGroup parent, int imageCount) {
        return LayoutInflater.from(parent.getContext()).inflate(getLayoutResource(imageCount), parent, false);
    }

    public void bindView(View view, RealmList<Attachment> attachments, View.OnClickListener clickListener,
                         View.OnLongClickListener longClickListener) {

        if (attachments.size() == 1) {
            ImageView imageView = getImageView(view, 0);
            imageView.setBackgroundResource(R.drawable.ng_chat_photo_outline);
            imageView.setClipToOutline(true);
            bindOneImage(attachments.get(0), view, imageView);
            imageView.setOnClickListener(clickListener);
            imageView.setOnLongClickListener(longClickListener);
        } else {
            TextView tvCounter = view.findViewById(R.id.tvCounter);
            int index = 0;
            loop:
            for (Attachment attachment : attachments) {
                if (index > 5)
                    break loop;

                ImageView imageView = getImageView(view, index);
                if (imageView != null) {
                    bindImage(attachment, view, imageView);
                    imageView.setOnClickListener(clickListener);
                    imageView.setOnLongClickListener(longClickListener);
                }
                index++;
            }

            if (tvCounter != null) {
                if (attachments.size() > MAX_IMAGE_IN_GRID) {
                    tvCounter.setText(new StringBuilder("+").append(attachments.size() - MAX_IMAGE_IN_GRID));
                    tvCounter.setVisibility(View.VISIBLE);
                } else tvCounter.setVisibility(View.GONE);
            }
        }
    }

    private void bindImage(Attachment attachment, View parent, ImageView imageView) {
        imageRequest(Glide.with(parent).asDrawable(), attachment)
                .centerCrop()
                .placeholder(R.drawable.ic_recent_image_placeholder)
                .error(R.drawable.ic_recent_image_placeholder)
                .into(imageView);
    }

    private void bindOneImage(Attachment attachment, View parent, ImageView imageView) {
        if (attachment.getProtectedSource() != null && android.text.TextUtils.isEmpty(attachment.getFilePath())) {
            Glide.with(imageView).clear(imageView);
            int side = Math.round(88 * imageView.getResources().getDisplayMetrics().density);
            ((ChatPhotoPreview) imageView).setPreviewBox(side);
            imageView.setScaleType(ImageView.ScaleType.CENTER);
            imageView.setImageResource(R.drawable.ic_download);
            imageView.setContentDescription(parent.getContext().getString(R.string.ng_download_photo));
            return;
        }
        ((ChatPhotoPreview) imageView).setPreviewBox(0);
        bindSinglePreview(imageView, attachment.getFilePath(), attachment.getFileUrl(),
                attachment.getProtectedSource() != null);
    }

    public static void bindSinglePreview(ImageView imageView, String path, String url, boolean protectedPhoto) {
        bindSinglePreview(imageView, path, url, protectedPhoto, null);
    }

    public static void bindSinglePreview(ImageView imageView, String path, String url, boolean protectedPhoto,
                                         @Nullable Runnable artworkReady) {
        int maxSize = imageView.getResources().getDimensionPixelSize(R.dimen.max_chat_image_size);
        var request = Glide.with(imageView).asDrawable();
        if (artworkReady != null) {
            // Glide can reuse an equivalent request and keep its previous listener.
            // A sticker rebind needs a fresh listener for the current row binding.
            Glide.with(imageView).clear(imageView);
            request.addListener(new RequestListener<Drawable>() {
                @Override public boolean onLoadFailed(GlideException failure, Object model,
                                                      Target<Drawable> target, boolean first) {
                    return false;
                }

                @Override public boolean onResourceReady(Drawable artwork, Object model, Target<Drawable> target,
                                                        DataSource source, boolean first) {
                    androidx.core.content.ContextCompat.getMainExecutor(imageView.getContext()).execute(artworkReady);
                    return false;
                }
            });
        }
        imageRequest(request, path, url, protectedPhoto)
                .override(maxSize, maxSize)
                .fitCenter()
                .placeholder(R.drawable.ic_recent_image_placeholder)
                .error(R.drawable.ic_recent_image_placeholder)
                .into(imageView);
    }

    private static RequestBuilder<Drawable> imageRequest(RequestBuilder<Drawable> request, Attachment attachment) {
        return imageRequest(request, attachment.getFilePath(), attachment.getFileUrl(),
                attachment.getProtectedSource() != null);
    }

    private static RequestBuilder<Drawable> imageRequest(RequestBuilder<Drawable> request, String path,
                                                         String url, boolean protectedPhoto) {
        if (protectedPhoto) {
            return request.diskCacheStrategy(DiskCacheStrategy.NONE).load(path);
        }
        boolean allowDownload = SettingsManager.connectionLoadImages();
        RequestBuilder<Drawable> remote = request.clone().load(url)
                .diskCacheStrategy(DiskCacheStrategy.DATA).onlyRetrieveFromCache(!allowDownload);
        if (android.text.TextUtils.isEmpty(path)) return remote;
        RequestBuilder<Drawable> local = request.load(path);
        return android.text.TextUtils.isEmpty(url) ? local : local.error(remote);
    }

    private int getLayoutResource(int imageCount) {
        switch (imageCount) {
            case 1:
                return R.layout.image_grid_1;
            case 2:
                return R.layout.image_grid_2;
            case 3:
                return R.layout.image_grid_3;
            case 4:
                return R.layout.image_grid_4;
            case 5:
                return R.layout.image_grid_5;
            default:
                return R.layout.image_grid_6;
        }
    }

    private ImageView getImageView(View view, int index) {
        switch (index) {
            case 1:
                return view.findViewById(R.id.ivImage1);
            case 2:
                return view.findViewById(R.id.ivImage2);
            case 3:
                return view.findViewById(R.id.ivImage3);
            case 4:
                return view.findViewById(R.id.ivImage4);
            case 5:
                return view.findViewById(R.id.ivImage5);
            default:
                return view.findViewById(R.id.ivImage0);
        }
    }
}
