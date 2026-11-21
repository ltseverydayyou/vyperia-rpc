package com.vyperia.rpc;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class IconResolver {
    private static final long TTL = 68L * 60 * 60 * 1000, MISS = 10L * 60 * 1000;
    private final Context ctx;
    private final SharedPreferences cache, prefs;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Set<String> pending = new HashSet<>();
    private volatile boolean closed;
    record Image(String reference, String status) {}

    IconResolver(Context ctx, SharedPreferences prefs) {
        this.ctx = ctx;
        this.prefs = prefs;
        cache = ctx.getSharedPreferences("icon_cache", Context.MODE_PRIVATE);
    }

    Image resolve(String pkg, boolean connected, Runnable changed) {
        String mode = RpcPrefs.iconMode(prefs, pkg);
        if (mode.equals(RpcPrefs.CUSTOM)) {
            String ref = RpcPrefs.iconReference(prefs, pkg);
            if (ref.isEmpty()) return new Image("", "Discord icon · configure a custom image");
            return new Image(ref, ref.startsWith("https://") ? "Hosted image" : "Discord asset · " + ref);
        }
        if (!mode.equals(RpcPrefs.INSTALLED)) return new Image("", "Discord application icon");
        if (pkg.isEmpty()) return new Image("", "Discord icon · choose an app for an installed icon");
        if (!prefs.getBoolean("iconUploadConsent", false)) return new Image("", "Discord icon · icon hosting is off");
        if (closed) return new Image("", "Discord application icon");

        String key;
        try {
            long version = ctx.getPackageManager().getPackageInfo(pkg, 0).lastUpdateTime;
            key = "installed:" + pkg + ":" + version;
        } catch (Exception e) {
            return new Image("", "Discord icon · app is unavailable");
        }
        String stored = cache.getString(key, "");
        long age = System.currentTimeMillis() - cache.getLong(key + ".time", 0);
        if (age >= 0 && age < (stored.isEmpty() ? MISS : TTL)) {
            return stored.isEmpty() ? new Image("", "Discord icon · hosting failed, will retry")
                : new Image(stored, "Installed icon · public URL ready");
        }
        if (!connected) return new Image("", "Installed icon will upload when connected");
        synchronized (pending) { if (!pending.add(key)) return new Image("", "Preparing installed icon…"); }
        worker.execute(() -> {
            String ready = "";
            try {
                if (!closed && prefs.getBoolean("iconUploadConsent", false)
                    && RpcPrefs.iconMode(prefs, pkg).equals(RpcPrefs.INSTALLED)) {
                    byte[] png = render(ctx, pkg);
                    if (!closed && prefs.getBoolean("iconUploadConsent", false)) ready = upload(png);
                }
            } catch (Exception ignored) {}
            synchronized (pending) { pending.remove(key); }
            if (!closed) {
                cache.edit().putString(key, ready).putLong(key + ".time", System.currentTimeMillis()).apply();
                changed.run();
            }
        });
        return new Image("", "Preparing installed icon…");
    }

    static byte[] render(Context ctx, String pkg) throws Exception {
        Drawable icon = ctx.getPackageManager().getApplicationIcon(pkg);
        Bitmap bitmap = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888);
        try {
            int width = icon.getIntrinsicWidth(), height = icon.getIntrinsicHeight();
            double scale = 256.0 / Math.max(1, Math.max(width, height));
            int w = width < 1 || height < 1 ? 256 : (int) Math.round(width * scale);
            int h = width < 1 || height < 1 ? 256 : (int) Math.round(height * scale);
            icon.setBounds((256 - w) / 2, (256 - h) / 2, (256 + w) / 2, (256 + h) / 2);
            icon.draw(new Canvas(bitmap));
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, png)) throw new IOException("PNG encoding failed");
            return png.toByteArray();
        } finally {
            bitmap.recycle();
        }
    }

    private String upload(byte[] png) throws Exception {
        String boundary = "Vyperia" + UUID.randomUUID().toString().replace("-", "");
        HttpURLConnection conn = (HttpURLConnection) new URL("https://litterbox.catbox.moe/resources/internals/api.php").openConnection();
        conn.setConnectTimeout(9000);
        conn.setReadTimeout(12000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        conn.setRequestProperty("User-Agent", "VyperiaRPC/1.1");
        try {
            String header = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"reqtype\"\r\n\r\nfileupload\r\n--"
                + boundary + "\r\nContent-Disposition: form-data; name=\"time\"\r\n\r\n72h\r\n--" + boundary
                + "\r\nContent-Disposition: form-data; name=\"fileToUpload\"; filename=\"icon.png\"\r\nContent-Type: image/png\r\n\r\n";
            byte[] prefix = header.getBytes(StandardCharsets.UTF_8);
            byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(prefix.length + png.length + suffix.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(prefix);
                out.write(png);
                out.write(suffix);
            }
            if (conn.getResponseCode() != 200) return "";
            try (InputStream input = conn.getInputStream()) {
                byte[] buf = new byte[1024];
                int size = 0;
                while (size < buf.length) {
                    int count = input.read(buf, size, buf.length - size);
                    if (count < 0) break;
                    size += count;
                }
                String url = new String(buf, 0, size, StandardCharsets.UTF_8).trim();
                return !RpcPrefs.safeImage(url).isEmpty() && "litter.catbox.moe".equals(Uri.parse(url).getHost()) ? url : "";
            }
        } finally {
            conn.disconnect();
        }
    }

    void close() {
        closed = true;
        worker.shutdownNow();
    }
}
