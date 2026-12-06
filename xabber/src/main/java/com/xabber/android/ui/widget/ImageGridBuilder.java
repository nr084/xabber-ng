package com.xabber.android.ui.widget;

import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;


import com.bumptech.glide.Glide;
import com.xabber.android.data.SettingsManager;
import com.xabber.android.R;
import com.xabber.android.data.database.messagerealm.Attachment;
import com.xabber.android.data.extension.file.FileManager;
import com.bumptech.glide.RequestBuilder;

import io.realm.RealmList;

public class ImageGridBuilder {

    private static final int MAX_IMAGE_IN_GRID = 5;

    public View inflateView(ViewGroup parent, int imageCount) {
        return LayoutInflater.from(parent.getContext()).inflate(getLayoutResource(imageCount), parent, false);
    }

    public void bindView(View view, RealmList<Attachment> attachments, View.OnClickListener clickListener) {

        if (attachments.size() == 1) {
            ImageView imageView = getImageView(view, 0);
            bindOneImage(attachments.get(0), view, imageView);
            imageView.setOnClickListener(clickListener);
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
        Integer imageWidth = attachment.getImageWidth();
        Integer imageHeight = attachment.getImageHeight();
        imageView.setAdjustViewBounds(true);
        if (attachment.getProtectedSource() != null && attachment.getFilePath() == null) {
            int side = Math.round(88 * imageView.getResources().getDisplayMetrics().density);
            imageView.getLayoutParams().width = side;
            imageView.getLayoutParams().height = side;
            imageView.setScaleType(ImageView.ScaleType.CENTER);
            imageView.setImageResource(R.drawable.ic_download);
            imageView.setContentDescription(parent.getContext().getString(R.string.ng_download_photo));
            return;
        }
        if (imageWidth != null && imageHeight != null && imageWidth > 0 && imageHeight > 0) {
            FileManager.scaleImage(imageView.getLayoutParams(), imageHeight, imageWidth);
        }
        imageRequest(Glide.with(parent).asDrawable(), attachment)
                .placeholder(R.drawable.ic_recent_image_placeholder)
                .error(R.drawable.ic_recent_image_placeholder)
                .into(imageView);
    }

    private RequestBuilder<Drawable> imageRequest(RequestBuilder<Drawable> request, Attachment attachment) {
        String path = attachment.getFilePath();
        String url = attachment.getProtectedSource() == null && SettingsManager.connectionLoadImages()
                ? attachment.getFileUrl() : null;
        if (path == null || path.isEmpty()) return request.load(url);
        RequestBuilder<Drawable> local = request.clone().load(path);
        if (url != null && !url.isEmpty()) local.error(request.load(url)
                .error(R.drawable.ic_recent_image_placeholder));
        return local;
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
