// SPDX-License-Identifier: GPL-3.0-only
package com.xabber.android.ui.adapter.chat;

import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.xabber.android.R;

import org.junit.Test;
import org.junit.runner.RunWith;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(AndroidJUnit4.class)
public class ChatMediaLayoutTest {
    @Test
    public void photoPositionUsesTheCurrentLanguage() {
        var context = InstrumentationRegistry.getInstrumentation().getTargetContext();
        var localized = new android.content.res.Configuration(context.getResources().getConfiguration());
        localized.setLocale(java.util.Locale.forLanguageTag("ru-RU"));
        assertEquals("1 из 1", context.createConfigurationContext(localized)
                .getString(R.string.ng_photo_position, 1, 1));
        localized.setLocale(java.util.Locale.US);
        assertEquals("2 of 3", context.createConfigurationContext(localized)
                .getString(R.string.ng_photo_position, 2, 3));
    }

    @Test
    public void outgoingPhotoUsesTheLocalCopyWhenRemoteImagesAreDisabled() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        var prefs = android.preference.PreferenceManager.getDefaultSharedPreferences(context);
        String key = context.getString(R.string.connection_load_images_key);
        boolean previous = prefs.getBoolean(key, true);
        boolean stored = prefs.contains(key);
        var file = java.io.File.createTempFile("photo-preview", ".png", context.getCacheDir());
        try {
            var bitmap = android.graphics.Bitmap.createBitmap(96, 64, android.graphics.Bitmap.Config.ARGB_8888);
            try (var output = new java.io.FileOutputStream(file)) {
                bitmap.eraseColor(Color.MAGENTA);
                bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output);
            } finally {
                bitmap.recycle();
            }
            prefs.edit().putBoolean(key, false).commit();
            var preview = new java.util.concurrent.atomic.AtomicReference<android.widget.ImageView>();
            instrumentation.runOnMainSync(() -> {
                var themed = new ContextThemeWrapper(context, R.style.ThemeDark);
                var view = LayoutInflater.from(themed).inflate(R.layout.item_message_noflex, null);
                var holder = new FileMessageVH(view, null, null, null, R.style.ThemeDark);
                var message = new com.xabber.android.data.database.messagerealm.MessageItem();
                var attachment = new com.xabber.android.data.database.messagerealm.Attachment();
                attachment.setIsImage(true);
                attachment.setFilePath(file.getPath());
                attachment.setImageWidth(96);
                attachment.setImageHeight(64);
                message.setAttachments(new io.realm.RealmList<>(attachment));
                holder.setupImageOrFile(message, themed);
                assertEquals(View.VISIBLE, view.findViewById(R.id.imageGridContainer).getVisibility());
                var image = (android.widget.ImageView) view.findViewById(R.id.ivImage0);
                assertTrue(image != null);
                view.measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.AT_MOST));
                view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
                preview.set(image);
            });
            var loaded = new java.util.concurrent.atomic.AtomicBoolean();
            for (int attempt = 0; attempt < 30 && !loaded.get(); attempt++) {
                instrumentation.runOnMainSync(() -> {
                    var drawable = preview.get().getDrawable();
                    loaded.set(drawable instanceof android.graphics.drawable.BitmapDrawable photo
                            && photo.getBitmap().getPixel(0, 0) == Color.MAGENTA);
                });
                if (!loaded.get()) Thread.sleep(100);
            }
            assertTrue("The outgoing bubble should display the local bitmap", loaded.get());
        } finally {
            if (stored) prefs.edit().putBoolean(key, previous).commit();
            else prefs.edit().remove(key).commit();
            file.delete();
        }
    }

    @Test
    public void existingProtectedPhotoUsesACompactDownloadPreview() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = new ContextThemeWrapper(instrumentation.getTargetContext(), R.style.ThemeDark);
            var view = LayoutInflater.from(context).inflate(R.layout.item_message_noflex, null);
            var holder = new FileMessageVH(view, null, null, null, R.style.ThemeDark);
            var attachment = new com.xabber.android.data.database.messagerealm.Attachment();
            attachment.setMimeType("image/jpeg");
            attachment.setProtectedSource(new byte[]{1});
            var message = new com.xabber.android.data.database.messagerealm.MessageItem();
            message.setAttachments(new io.realm.RealmList<>(attachment));

            holder.setupImageOrFile(message, context);

            View preview = view.findViewById(R.id.ivImage0);
            assertEquals(View.GONE, view.findViewById(R.id.fileLayout).getVisibility());
            assertEquals(context.getString(R.string.ng_download_photo), preview.getContentDescription());
            preview.measure(View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            assertEquals(preview.getMeasuredWidth(), preview.getMeasuredHeight());
            assertTrue(preview.getMeasuredWidth() < context.getResources()
                    .getDimensionPixelSize(R.dimen.max_chat_image_size));
        });
    }

    @Test
    public void stickerHasNoFrameWhileLoadingAndRecycledPhotoRestoresIt() throws Exception {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var target = instrumentation.getTargetContext();
        var file = java.io.File.createTempFile("sticker-preview", ".png", target.getCacheDir());
        var row = new java.util.concurrent.atomic.AtomicReference<View>();
        var holder = new java.util.concurrent.atomic.AtomicReference<FileMessageVH>();
        var loadingHeight = new java.util.concurrent.atomic.AtomicInteger();
        var item = new com.xabber.android.data.database.messagerealm.MessageItem();
        var image = new com.xabber.android.data.database.messagerealm.Attachment();
        try {
            var bitmap = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
            try (var stream = new java.io.FileOutputStream(file)) {
                bitmap.eraseColor(Color.MAGENTA);
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream));
            } finally {
                bitmap.recycle();
            }
            image.setFilePath(file.getPath());
            image.setIsImage(true);
            item.setAttachments(new io.realm.RealmList<>(image));
            item.setSticker(true);
            item.setText("Frog sticker");
            instrumentation.runOnMainSync(() -> {
                var context = new ContextThemeWrapper(target, R.style.ThemeDark);
                row.set(LayoutInflater.from(context).inflate(R.layout.item_message_noflex, null));
                View bubble = row.get().findViewById(R.id.message_balloon);
                bubble.setBackgroundResource(R.drawable.ng_bubble_middle);
                holder.set(new FileMessageVH(row.get(), null, null, null, R.style.ThemeDark));
                row.get().findViewById(R.id.message_text).setVisibility(View.VISIBLE);
                holder.get().setupImageOrFile(item, context);
                assertEquals(View.GONE, row.get().findViewById(R.id.message_text).getVisibility());
                assertEquals("Frog sticker", holder.get().messageImage.getContentDescription());
                assertEquals(null, bubble.getBackground());
                bubble.setBackgroundResource(R.drawable.ng_bubble_middle);
                holder.get().setMessageContentPadding(false, true, true, true, context);
                assertEquals(null, bubble.getBackground());
                row.get().measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.AT_MOST));
                loadingHeight.set(row.get().getMeasuredHeight());
            });
            var loaded = new java.util.concurrent.atomic.AtomicBoolean();
            for (int attempt = 0; attempt < 30 && !loaded.get(); attempt++) {
                instrumentation.runOnMainSync(() -> {
                    var drawable = holder.get().messageImage.getDrawable();
                    loaded.set(drawable instanceof android.graphics.drawable.BitmapDrawable artwork
                            && artwork.getBitmap().getPixel(0, 0) == Color.MAGENTA);
                });
                if (!loaded.get()) Thread.sleep(100);
            }
            assertTrue("The sticker should load its artwork", loaded.get());
            instrumentation.runOnMainSync(() -> {
                View preview = row.get().findViewById(R.id.message_image);
                assertEquals(null, preview.getBackground());
                assertEquals(View.GONE, row.get().findViewById(R.id.message_text).getVisibility());
                row.get().findViewById(R.id.message_text).setVisibility(View.VISIBLE);
                holder.get().setupImageOrFile(item, row.get().getContext());
                assertEquals(View.GONE, row.get().findViewById(R.id.message_text).getVisibility());
                row.get().measure(View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(1600, View.MeasureSpec.AT_MOST));
                assertEquals(loadingHeight.get(), row.get().getMeasuredHeight());
                item.setSticker(false);
                row.get().findViewById(R.id.message_balloon).setBackgroundResource(R.drawable.ng_bubble_middle);
                holder.get().setupImageOrFile(item, row.get().getContext());
                assertEquals(255, row.get().findViewById(R.id.message_balloon).getBackground().getAlpha());
                assertTrue(row.get().findViewById(R.id.imageGridContainer).getClipToOutline());
            });
        } finally {
            file.delete();
        }
    }

    @Test
    public void previewAndAlbumStayWithinRoundedBubbleAtNarrowAndWideWidths() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            for (int theme : new int[]{R.style.Theme, R.style.ThemeDark}) {
                var context = new ContextThemeWrapper(instrumentation.getTargetContext(), theme);
                var inflater = LayoutInflater.from(context);
                for (int count : new int[]{1, 2, 3, 4, 5, 6, 9}) {
                    var row = inflater.inflate(R.layout.item_message_noflex, null);
                    var holder = new FileMessageVH(row, null, null, null, theme);
                    var item = new com.xabber.android.data.database.messagerealm.MessageItem();
                    var photos = new io.realm.RealmList<com.xabber.android.data.database.messagerealm.Attachment>();
                    for (int index = 0; index < count; index++) {
                        var photo = new com.xabber.android.data.database.messagerealm.Attachment();
                        photo.setIsImage(true);
                        photos.add(photo);
                    }
                    item.setAttachments(photos);
                    var bubble = (LinearLayout) row.findViewById(R.id.message_balloon);
                    bubble.setBackgroundResource(R.drawable.ng_bubble_in);
                    for (boolean sticker : count == 1 ? new boolean[]{true, false} : new boolean[]{false}) {
                        item.setSticker(sticker);
                        holder.setupImageOrFile(item, context);
                        holder.setMessageContentPadding(false, true, false, true, context);
                        View media = row.findViewById(sticker ? R.id.message_image : R.id.imageGridContainer);
                        for (int widthDp : new int[]{148, 260, 440}) {
                            int rowWidth = com.xabber.android.utils.Utils.dipToPx(widthDp, context);
                            row.measure(View.MeasureSpec.makeMeasureSpec(rowWidth, View.MeasureSpec.EXACTLY),
                                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
                            row.layout(0, 0, row.getMeasuredWidth(), row.getMeasuredHeight());
                            assertTrue(media.getMeasuredWidth() > 0);
                            assertTrue(media.getMeasuredHeight() > 0);
                            assertEquals(!sticker, media.getClipToOutline());
                            assertTrue(media.getLeft() >= com.xabber.android.utils.Utils.dipToPx(9, context));
                            assertTrue(media.getTop() >= com.xabber.android.utils.Utils.dipToPx(4, context));
                            assertTrue(media.getRight() <= bubble.getWidth() - bubble.getPaddingRight());
                            assertTrue(media.getBottom() <= bubble.getHeight() - bubble.getPaddingBottom());
                        }
                    }
                }
            }
        });
    }

    @Test
    public void attachmentSheetUsesTheSelectedChatTheme() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        var context = instrumentation.getTargetContext();
        instrumentation.runOnMainSync(() -> {
            for (boolean dark : new boolean[]{true, false}) {
                var themed = new ContextThemeWrapper(context, dark ? R.style.ThemeDark : R.style.Theme);
                var sheet = LayoutInflater.from(themed).inflate(R.layout.attach_dialog, null);
                int expected = dark ? context.getColor(R.color.ng_dark_surface) : Color.WHITE;
                assertEquals(expected, ((ColorDrawable) sheet.getBackground()).getColor());
            }
        });
    }

    @Test
    public void cropActionsFollowTheImageAndReactionsFinishTheBubble() {
        var instrumentation = InstrumentationRegistry.getInstrumentation();
        instrumentation.runOnMainSync(() -> {
            var context = new ContextThemeWrapper(instrumentation.getTargetContext(), R.style.ThemeDark);
            var inflater = LayoutInflater.from(context);
            var crop = (LinearLayout) inflater.inflate(R.layout.crop__activity_crop, null);
            View photo = crop.findViewById(com.soundcloud.android.crop.R.id.crop_image);
            View actions = crop.findViewById(com.soundcloud.android.crop.R.id.done_cancel_bar);
            assertTrue(crop.indexOfChild(actions) > crop.indexOfChild(photo));
            View save = crop.findViewById(com.soundcloud.android.crop.R.id.btn_done);
            assertTrue(save.getMinimumHeight() >= 48 * context.getResources().getDisplayMetrics().density - 1);

            for (int layout : new int[]{R.layout.item_message, R.layout.item_message_noflex,
                    R.layout.item_message_crowdfunding, R.layout.item_message_noflex_crowdfunding}) {
                var row = inflater.inflate(layout, null);
                var bubble = (LinearLayout) row.findViewById(R.id.message_balloon);
                View reactions = row.findViewById(R.id.message_reactions);
                assertEquals(bubble.getChildCount() - 1, bubble.indexOfChild(reactions));
                assertEquals(Gravity.END, ((LinearLayout.LayoutParams) reactions.getLayoutParams()).gravity);
            }
        });
    }
}
