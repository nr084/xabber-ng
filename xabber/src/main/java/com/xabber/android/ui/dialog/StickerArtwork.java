package com.xabber.android.ui.dialog;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;

import androidx.core.graphics.PathParser;

import org.json.JSONArray;
import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class StickerArtwork {
    private static JSONArray catalog;

    private StickerArtwork() {}

    static synchronized List<Pack> load(Context context) {
        String language = context.getResources().getConfiguration().getLocales().get(0).getLanguage();
        String key = "ru".equals(language) ? "ru" : "en";
        try {
            if (catalog == null) {
                try (var source = context.getAssets().open("illustrated-stickers.json")) {
                    var bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int count;
                    while ((count = source.read(buffer)) != -1) bytes.write(buffer, 0, count);
                    catalog = new JSONArray(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
                }
            }
            List<Pack> packs = new ArrayList<>();
            for (int index = 0; index < catalog.length(); index++) {
                var pack = catalog.getJSONObject(index);
                var title = pack.getString(key);
                var entries = pack.getJSONArray("stickers");
                List<Sticker> stickers = new ArrayList<>();
                for (int item = 0; item < entries.length(); item++) {
                    var entry = entries.getJSONObject(item);
                    var description = title + " · " + entry.getString(key);
                    stickers.add(new Sticker(entry.getString("id"), description, entry.getJSONArray("layers")));
                }
                packs.add(new Pack(title, stickers));
            }
            return packs;
        } catch (IOException | JSONException error) {
            throw new IllegalStateException("Cannot read bundled sticker artwork", error);
        }
    }

    record Pack(String title, List<Sticker> stickers) {}

    public static final class Sticker {
        private final String id;
        private final String description;
        private final JSONArray layers;

        private Sticker(String id, String description, JSONArray layers) {
            this.id = id;
            this.description = description;
            this.layers = layers;
        }

        String id() { return id; }

        public String description() {
            return description;
        }

        Bitmap render(int size) {
            Bitmap bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bitmap);
            canvas.scale(size / 256f, size / 256f);
            try {
                JSONArray placement = layers.getJSONArray(0);
                if (placement.length() >= 7) {
                    canvas.translate(128, 128 + (float) placement.getDouble(6));
                    canvas.rotate((float) placement.getDouble(4));
                    float scale = (float) placement.getDouble(5);
                    canvas.scale(scale, scale);
                    canvas.translate(-128, -128);
                }
            } catch (JSONException error) {
                bitmap.recycle();
                throw new IllegalStateException("Invalid bundled sticker placement", error);
            }
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            try {
                for (int index = 0; index < layers.length(); index++) {
                    JSONArray layer = layers.getJSONArray(index);
                    Path path = PathParser.createPathFromPathData(layer.getString(0));
                    String fill = layer.getString(1);
                    String stroke = layer.getString(2);
                    if (!"none".equals(fill)) {
                        paint.setColor(Color.parseColor(fill));
                        paint.setStyle(Paint.Style.FILL);
                        canvas.drawPath(path, paint);
                    }
                    if (!"none".equals(stroke)) {
                        paint.setColor(Color.parseColor(stroke));
                        paint.setStyle(Paint.Style.STROKE);
                        paint.setStrokeWidth((float) layer.getDouble(3));
                        canvas.drawPath(path, paint);
                    }
                }
            } catch (JSONException error) {
                bitmap.recycle();
                throw new IllegalStateException("Invalid bundled sticker illustration", error);
            }
            return bitmap;
        }

        public File writeTo(File cacheDir) throws IOException {
            Bitmap artwork = render(256);
            File file = File.createTempFile("ng-sticker--" + id + "--", ".png", cacheDir);
            try (var stream = new FileOutputStream(file)) {
                if (!artwork.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    throw new IOException("Unable to encode sticker");
            } catch (IOException error) {
                file.delete();
                throw error;
            } finally {
                artwork.recycle();
            }
            return file;
        }
    }
}
