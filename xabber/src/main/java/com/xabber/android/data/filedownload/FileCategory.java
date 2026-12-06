package com.xabber.android.data.filedownload;

import com.xabber.android.R;
import com.xabber.android.data.Application;

public enum FileCategory {
    image,
    audio,
    video,
    document,
    pdf,
    table,
    presentation,
    archive,
    file;

    public static FileCategory determineFileCategory(String mimeType) {
        if (mimeType == null) return FileCategory.file;

        if (mimeType.contains("image/")) {
            return FileCategory.image;

        } else if (mimeType.contains("audio/")) {
            return FileCategory.audio;

        } else if (mimeType.contains("video/")) {
            return FileCategory.video;

        } else if (mimeType.contains("text/") || mimeType.equals("application/json")
                || mimeType.equals("application/xml")
                || mimeType.equals("application/vnd.oasis.opendocument.text")
                || mimeType.equals("application/vnd.oasis.opendocument.graphics")
                || mimeType.equals("application/msword")) {
            return FileCategory.document;

        } else if (mimeType.equals("application/pdf")) {
            return FileCategory.pdf;

        } else if (mimeType.equals("application/vnd.oasis.opendocument.spreadsheet")
                || mimeType.equals("application/vnd.ms-excel")) {
            return FileCategory.table;

        } else if (mimeType.equals("application/vnd.ms-powerpoint")
                || mimeType.equals("application/vnd.oasis.opendocument.presentation")) {
            return FileCategory.presentation;

        } else if (mimeType.equals("application/zip") || mimeType.equals("application/gzip")
                || mimeType.equals("application/x-rar-compressed")
                || mimeType.equals("application/x-tar")
                || mimeType.equals("application/x-7z-compressed")) {
            return FileCategory.archive;

        } else {
            return FileCategory.file;
        }
    }

    public static String getCategoryName(FileCategory category, boolean withHtml) {
        int labelId = switch (category) {
            case image -> R.string.ng_chat_preview_photo;
            case audio -> R.string.attachment_category_audio;
            case video -> R.string.attachment_category_video;
            case document -> R.string.attachment_category_document;
            case pdf -> R.string.attachment_category_pdf;
            case table -> R.string.attachment_category_table;
            case presentation -> R.string.attachment_category_presentation;
            case archive -> R.string.attachment_category_archive;
            case file -> R.string.ng_chat_preview_file;
        };
        String label = Application.getInstance().getApplicationContext().getString(labelId) + ":";
        return withHtml ? "<font color='#1565c0'>" + label + "</font> " : label + " ";
    }
}
