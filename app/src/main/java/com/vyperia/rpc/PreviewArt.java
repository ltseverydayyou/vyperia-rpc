package com.vyperia.rpc;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;
import android.os.SystemClock;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

final class PreviewArt {
    private static final int MAX_BYTES = 1_048_576;
    private final LruCache<String, Bitmap> cache = new LruCache<>(6);
    private final LruCache<String, Long> misses = new LruCache<>(12);

    Bitmap load(String address) {
        Bitmap saved = cache.get(address);
        if (saved != null) return saved;
        Long retry = misses.get(address);
        if (retry != null && SystemClock.elapsedRealtime() < retry) return null;
        try {
            Bitmap image = request(address);
            if (image != null) {
                cache.put(address, image);
                return image;
            }
        } catch (IOException ignored) {}
        misses.put(address, SystemClock.elapsedRealtime() + 120_000L);
        return null;
    }

    private Bitmap request(String address) throws IOException {
        for (int attempt = 0; attempt < 3; attempt++) {
            if (!RpcPrefs.safeImage(address).startsWith("https://")) return null;
            URL url = new URL(address);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6500);
            conn.setReadTimeout(6500);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "image/*");
            try {
                int status = conn.getResponseCode();
                if (status >= 300 && status < 400) {
                    String redirect = conn.getHeaderField("Location");
                    if (redirect == null) return null;
                    address = new URL(url, redirect).toExternalForm();
                    continue;
                }
                if (status != 200 || conn.getContentLengthLong() > MAX_BYTES) return null;
                try (InputStream in = conn.getInputStream(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
                    byte[] chunk = new byte[8192];
                    for (int size; (size = in.read(chunk)) > 0;) {
                        if (bytes.size() + size > MAX_BYTES) return null;
                        bytes.write(chunk, 0, size);
                    }
                    byte[] data = bytes.toByteArray();
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                    int longest = Math.max(opts.outHeight, opts.outWidth);
                    if (longest < 1 || longest > 8192) return null;
                    opts.inSampleSize = Math.max(1, Integer.highestOneBit(longest / 192));
                    opts.inJustDecodeBounds = false;
                    return BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                }
            } finally { conn.disconnect(); }
        }
        return null;
    }
}
