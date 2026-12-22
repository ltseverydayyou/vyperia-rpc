package com.vyperia.rpc;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import org.json.JSONObject;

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
    private static final long HOUR = 60L * 60 * 1000, MISS = 10L * 60 * 1000;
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
        LauncherIcons.Choice choice=LauncherIcons.select(ctx,pkg,RpcPrefs.launcherIcon(prefs,pkg));
        try {
            long version = ctx.getPackageManager().getPackageInfo(pkg, 0).lastUpdateTime;
            key = "installed:v3:" + pkg + ":" + version + ":" + choice.key() + ":" + prefs.getBoolean("iconAltConsent", false);
        } catch (Exception e) {
            return new Image("", "Discord icon · app is unavailable");
        }
        String stored = cache.getString(key, "");
        long now = System.currentTimeMillis();
        long age = now - cache.getLong(key + ".time", 0);
        long life = stored.startsWith("https://tempfile.org/") ? 48 * HOUR : 72 * HOUR;
        boolean usable = !stored.isEmpty() && age >= 0 && age < life;
        if (usable && age < life - 4 * HOUR) return new Image(stored, "Installed icon · public URL ready");
        long retry = cache.getLong(key + ".retry", 0);
        if (retry > now && retry - now <= MISS) return usable
            ? new Image(stored, "Installed icon · renewal pending")
            : new Image("", "Icon hosting failed · " + cache.getString(key + ".error", "will retry"));
        if (!connected) return usable ? new Image(stored, "Installed icon · cached")
            : new Image("", "Installed icon will upload when connected");
        synchronized (pending) {
            if (!pending.add(key)) return new Image(usable ? stored : "", "Preparing installed icon…");
        }
        worker.execute(() -> {
            String ready = "", error = "";
            try {
                if (allowed(pkg)) {
                    byte[] png = render(ctx, pkg, choice);
                    if (allowed(pkg)) {
                        if (prefs.getBoolean("iconAltConsent", false)) {
                            try { ready = upload(png, true); }
                            catch (Exception e) { error = failure(e); }
                        }
                        if (ready.isEmpty() && allowed(pkg)) {
                            try { ready = upload(png, false); }
                            catch (Exception e) { error = error.isEmpty() ? failure(e) : error + "; " + failure(e); }
                        }
                    }
                }
            } catch (Exception e) { error = failure(e); }
            if (!closed && allowed(pkg) && choice.key().equals(LauncherIcons.select(ctx,pkg,RpcPrefs.launcherIcon(prefs,pkg)).key())) {
                SharedPreferences.Editor edit = cache.edit();
                if (!ready.isEmpty()) edit.putString(key, ready).putLong(key + ".time", System.currentTimeMillis())
                    .remove(key + ".retry").remove(key + ".error");
                else edit.putLong(key + ".retry", System.currentTimeMillis() + MISS)
                    .putString(key + ".error", error.isEmpty() ? "will retry" : error);
                edit.apply();
            }
            synchronized (pending) { pending.remove(key); }
            if (!closed) changed.run();
        });
        return new Image(usable ? stored : "", "Preparing installed icon…");
    }

    private boolean allowed(String pkg) {
        return !closed && prefs.getBoolean("iconUploadConsent", false)
            && RpcPrefs.iconMode(prefs, pkg).equals(RpcPrefs.INSTALLED);
    }

    private static String failure(Exception e) {
        return e instanceof IOException && e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName();
    }

    static byte[] render(Context ctx, String pkg) throws Exception {
        return render(ctx,pkg,LauncherIcons.current(ctx,pkg));
    }

    static byte[] render(Context ctx,String pkg,LauncherIcons.Choice choice) throws Exception {
        Drawable icon = LauncherIcons.drawable(ctx,pkg,choice);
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

    private String upload(byte[] png, boolean alternate) throws Exception {
        String host = alternate ? "TempFile" : "Litterbox";
        String boundary = "Vyperia" + UUID.randomUUID().toString().replace("-", "");
        String endpoint = alternate ? "https://tempfile.org/api/upload/local"
            : "https://litterbox.catbox.moe/resources/internals/api.php";
        HttpURLConnection conn = (HttpURLConnection) new URL(endpoint).openConnection();
        conn.setConnectTimeout(9000);
        conn.setReadTimeout(12000);
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod("POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + boundary);
        conn.setRequestProperty("User-Agent", "VyperiaRPC/1.1.1");
        String url;
        try {
            String header = alternate
                ? "--" + boundary + "\r\nContent-Disposition: form-data; name=\"expiryHours\"\r\n\r\n48\r\n--" + boundary
                : "--" + boundary + "\r\nContent-Disposition: form-data; name=\"reqtype\"\r\n\r\nfileupload\r\n--"
                    + boundary + "\r\nContent-Disposition: form-data; name=\"time\"\r\n\r\n72h\r\n--" + boundary;
            header += "\r\nContent-Disposition: form-data; name=\"" + (alternate ? "files" : "fileToUpload")
                + "\"; filename=\"icon.png\"\r\nContent-Type: image/png\r\n\r\n";
            byte[] prefix = header.getBytes(StandardCharsets.UTF_8);
            byte[] suffix = ("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(prefix.length + png.length + suffix.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(prefix);
                out.write(png);
                out.write(suffix);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) throw new IOException(host + " HTTP " + code);
            try (InputStream input = conn.getInputStream()) {
                ByteArrayOutputStream body = new ByteArrayOutputStream();
                byte[] buf = new byte[1024];
                int count;
                while ((count = input.read(buf)) != -1) {
                    if (body.size() + count > 16384) throw new IOException(host + " invalid response");
                    body.write(buf, 0, count);
                }
                String response = body.toString("UTF-8").trim();
                if (alternate) {
                    JSONObject json = new JSONObject(response);
                    if (!json.optBoolean("success")) throw new IOException(host + " upload failed");
                    String id = json.getJSONArray("files").getJSONObject(0).getString("id");
                    if (!id.matches("[A-Za-z0-9]{11}")) throw new IOException(host + " invalid image ID");
                    url = "https://tempfile.org/" + id + "/preview";
                } else {
                    url = RpcPrefs.safeImage(response);
                    if (url.isEmpty() || !"litter.catbox.moe".equals(Uri.parse(url).getHost()))
                        throw new IOException(host + " invalid image URL");
                }
            }
        } finally {
            conn.disconnect();
        }
        verify(url, host);
        return url;
    }

    private static void verify(String url, String host) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(9000);
        conn.setReadTimeout(12000);
        conn.setInstanceFollowRedirects(false);
        try {
            int code = conn.getResponseCode();
            if (code != 200) throw new IOException(host + " image HTTP " + code);
            String type = conn.getContentType();
            if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("image/"))
                throw new IOException(host + " did not return an image");
            try (InputStream in = conn.getInputStream()) {
                byte[] magic = new byte[8];
                int size = 0;
                while (size < magic.length) {
                    int count = in.read(magic, size, magic.length - size);
                    if (count < 0) break;
                    size += count;
                }
                if (size != 8 || !java.util.Arrays.equals(magic, new byte[]{(byte)137,80,78,71,13,10,26,10}))
                    throw new IOException(host + " invalid PNG");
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
