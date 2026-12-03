package com.xabber.android.service;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** App-private attachment files; sharing uses an explicit FileProvider URI grant. */
public final class AttachmentStorage {
    // A hard upper bound also covers senders that omit or lie about Content-Length.
    public static final long MAX_ATTACHMENT_BYTES = 512L * 1024L * 1024L;

    private AttachmentStorage() { }

    public static File directory(Context context) throws IOException {
        File directory = new File(context.getFilesDir(), "attachments");
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create attachment directory");
        }
        return directory;
    }

    public static File createFile(Context context, String suppliedName) throws IOException {
        File directory = directory(context);
        String name = safeFileName(suppliedName);
        File file = new File(directory, name);
        if (!file.createNewFile()) {
            File parent = Files.createTempDirectory(directory.toPath(), "item-").toFile();
            try {
                file = Files.createFile(parent.toPath().resolve(name)).toFile();
            } catch (IOException failure) {
                parent.delete();
                throw failure;
            }
        }
        return file;
    }

    /** Never trust a peer-supplied filename or a content provider's display name. */
    public static String safeFileName(String suppliedName) {
        if (suppliedName == null) return "attachment";
        String cleaned = suppliedName.replaceAll("[\\\\/\\p{Cntrl}]", "_").trim();
        while (cleaned.startsWith(".")) cleaned = cleaned.substring(1);
        if (cleaned.isEmpty()) cleaned = "attachment";
        // Keep file creation comfortably below the usual 255-byte component limit,
        // including multibyte Unicode names.
        StringBuilder limited = new StringBuilder();
        int bytes = 0;
        for (int offset = 0; offset < cleaned.length();) {
            int point = cleaned.codePointAt(offset);
            int size = point <= 0x7f ? 1 : point <= 0x7ff ? 2 : point <= 0xffff ? 3 : 4;
            if (bytes + size > 180) break;
            limited.appendCodePoint(point);
            bytes += size;
            offset += Character.charCount(point);
        }
        return limited.toString();
    }
}
