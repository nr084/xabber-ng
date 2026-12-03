package com.xabber.android.data.extension.file;

import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;
import com.xabber.android.data.Application;
import com.xabber.android.service.AttachmentStorage;
import java.util.UUID;

/** Metadata from a granted content URI. No MediaStore.DATA/filesystem guessing. */
public final class UriUtils {
    private UriUtils() { }

    public static boolean uriIsImage(Uri uri) {
        return getMimeType(uri).startsWith("image/");
    }

    public static String getFullFileName(Uri uri) {
        String displayName = null;
        if (uri != null && "content".equals(uri.getScheme())) {
            try (Cursor cursor = Application.getInstance().getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    int column = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                    if (column >= 0) displayName = cursor.getString(column);
                }
            } catch (SecurityException | IllegalArgumentException ignored) {
                // A provider may omit metadata while still exposing its content stream.
            }
        }
        if (displayName == null || displayName.trim().isEmpty()) {
            String extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(getMimeType(uri));
            displayName = UUID.randomUUID().toString() + (extension == null ? "" : "." + extension);
        }
        return AttachmentStorage.safeFileName(displayName);
    }

    public static String getMimeType(Uri uri) {
        if (uri == null) return "application/octet-stream";
        try {
            String type = Application.getInstance().getContentResolver().getType(uri);
            if (type != null && !type.trim().isEmpty()) return type;
        } catch (SecurityException | IllegalArgumentException ignored) { }
        return "application/octet-stream";
    }
}
