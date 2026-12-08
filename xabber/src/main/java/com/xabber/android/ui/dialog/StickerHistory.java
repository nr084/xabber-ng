package com.xabber.android.ui.dialog;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.File;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

public final class StickerHistory {
    private static final Pattern FILE_ID = Pattern.compile("ng-sticker--([a-z]+-[0-9]+)--.+\\.png");
    private static final String COUNT = ".count";
    private static final String LAST = ".last";
    private final SharedPreferences storage;

    public StickerHistory(Context context) {
        this(context.getSharedPreferences("sticker_history", Context.MODE_PRIVATE));
    }

    StickerHistory(SharedPreferences storage) {
        this.storage = storage;
    }

    public static void recordSentFile(Context context, String path) {
        if (path == null) return;
        var match = FILE_ID.matcher(new File(path).getName());
        if (match.matches()) new StickerHistory(context).record(match.group(1), System.currentTimeMillis());
    }

    void record(String id, long time) {
        synchronized (StickerHistory.class) {
            storage.edit().putLong(id + COUNT, count(id) + 1).putLong(id + LAST, time).apply();
        }
    }

    void remove(String id) {
        synchronized (StickerHistory.class) {
            storage.edit().remove(id + COUNT).remove(id + LAST).apply();
        }
    }

    List<StickerArtwork.Sticker> ranked(List<StickerArtwork.Pack> catalog) {
        synchronized (StickerHistory.class) {
            var used = new ArrayList<StickerArtwork.Sticker>();
            for (var pack : catalog) {
                for (var sticker : pack.stickers()) {
                    if (count(sticker.id()) > 0) used.add(sticker);
                }
            }
            used.sort(Comparator.comparingLong((StickerArtwork.Sticker sticker) -> count(sticker.id()))
                    .thenComparingLong(sticker -> storage.getLong(sticker.id() + LAST, 0)).reversed());
            return used;
        }
    }

    private long count(String id) {
        return storage.getLong(id + COUNT, 0);
    }
}
