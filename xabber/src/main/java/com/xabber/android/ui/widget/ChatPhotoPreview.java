package com.xabber.android.ui.widget;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.appcompat.widget.AppCompatImageView;

import com.xabber.android.R;

/** Measures the photo against the space offered by the message bubble. */
public final class ChatPhotoPreview extends AppCompatImageView {
    private int previewBox;

    public ChatPhotoPreview(Context context, AttributeSet attrs) {
        super(context, attrs);
        setScaleType(ScaleType.FIT_CENTER);
    }

    public void setPreviewBox(int side) {
        if (previewBox == side) return;
        previewBox = side;
        requestLayout();
    }

    @Override public void setImageDrawable(Drawable drawable) {
        Drawable previous = getDrawable();
        super.setImageDrawable(drawable);
        if (previous != drawable) requestLayout();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        if (previewBox > 0) {
            int side = Math.min(availableSize(widthSpec, previewBox), availableSize(heightSpec, previewBox));
            setMeasuredDimension(resolveSize(side, widthSpec), resolveSize(side, heightSpec));
            return;
        }
        Drawable photo = getDrawable();
        if (photo == null || photo.getIntrinsicWidth() <= 0 || photo.getIntrinsicHeight() <= 0) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }

        int limit = getResources().getDimensionPixelSize(R.dimen.max_chat_image_size);
        int horizontalPadding = getPaddingLeft() + getPaddingRight();
        int verticalPadding = getPaddingTop() + getPaddingBottom();
        int width = photo.getIntrinsicWidth();
        int height = photo.getIntrinsicHeight();
        int maxWidth = Math.max(0, availableSize(widthSpec, limit) - horizontalPadding);
        int maxHeight = Math.max(0, availableSize(heightSpec, limit) - verticalPadding);
        double scale = Math.min(1, Math.min((double) maxWidth / width, (double) maxHeight / height));
        setMeasuredDimension(
                resolveSize((int) Math.round(width * scale) + horizontalPadding, widthSpec),
                resolveSize((int) Math.round(height * scale) + verticalPadding, heightSpec));
    }

    private static int availableSize(int spec, int limit) {
        return MeasureSpec.getMode(spec) == MeasureSpec.UNSPECIFIED
                ? limit : Math.min(limit, MeasureSpec.getSize(spec));
    }
}
