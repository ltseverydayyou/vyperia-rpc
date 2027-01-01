package com.vyperia.rpc;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

import java.nio.charset.StandardCharsets;

final class SocialNative {
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static boolean loaded, attempted, pumping;
    private static Context context;
    private static String storageIssue = "";

    private SocialNative() {}

    static boolean available(Context ctx) {
        long id = appId(ctx);
        if (id == 0) return false;
        if (!attempted) {
            attempted = true;
            try {
                System.loadLibrary("discord_partner_sdk");
                System.loadLibrary("vyperia_social");
                context = ctx.getApplicationContext();
                loaded = true;
                if (remembered()) {
                    String token = SessionVault.read(context, id);
                    if (!token.isEmpty()) restore(id, token);
                }
            } catch (LinkageError e) {
                loaded = false;
                android.util.Log.e("VyperiaRPC", "Social SDK could not load", e);
            }
        }
        return loaded;
    }

    static long appId(Context ctx) {
        try {
            return Monitor.appId(ctx.getPackageManager().getApplicationInfo(ctx.getPackageName(), PackageManager.GET_META_DATA)
                .metaData.getString("socialApplicationId", "").replaceFirst("^discord-", ""));
        } catch (RuntimeException | PackageManager.NameNotFoundException ignored) { return 0; }
    }

    static boolean init(Activity activity) {
        if (!available(activity)) return false;
        try {
            Class<?> cls = Class.forName("com.discord.socialsdk.DiscordSocialSdkInit");
            cls.getMethod("setEngineActivity", Activity.class).invoke(null, activity);
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            android.util.Log.e("VyperiaRPC", "Social SDK initialization failed", e);
            return false;
        }
    }

    static void startPump() {
        if (pumping) return;
        pumping = true;
        handler.post(loop);
    }

    private static final Runnable loop = new Runnable() {
        @Override public void run() {
            if (!loaded) { pumping = false; return; }
            pump();
            if (takeSessionChanged()) saveSession();
            if (needsPump()) handler.postDelayed(this, 200);
            else pumping = false;
        }
    };

    static void remember(Context ctx, boolean enabled) {
        ctx.getSharedPreferences(Monitor.PREF, Context.MODE_PRIVATE).edit().putBoolean("rememberDiscord", enabled).apply();
        if (enabled && available(ctx)) saveSession();
        if (!enabled) {
            SessionVault.clear(ctx);
            storageIssue = "";
        }
    }

    private static boolean remembered() {
        return context.getSharedPreferences(Monitor.PREF, Context.MODE_PRIVATE).getBoolean("rememberDiscord", true);
    }

    private static void saveSession() {
        if (!remembered()) return;
        String token = refreshKey();
        if (token == null || token.isEmpty()) {
            if (authState() != 2) SessionVault.clear(context);
            return;
        }
        try {
            SessionVault.save(context, appId(context), token);
            storageIssue = "";
        } catch (Exception e) {
            storageIssue = "This session could only be kept in memory";
        }
    }

    static String accountStatus() {
        String text = status();
        return storageIssue.isEmpty() ? text : text + " · " + storageIssue;
    }

    static void unlink(Context ctx) {
        SessionVault.clear(ctx);
        storageIssue = "";
        if (available(ctx)) {
            forget();
            startPump();
        }
    }

    static boolean publish(Presence data) {
        if (data == null) return publishNative(null,null,null,0,null,0,0,null,null,null);
        return publishNative(utf8(data.name()), utf8(data.details()), utf8(data.state()), data.start(), utf8(data.image()), data.type(), data.end(),utf8(data.largeText()),utf8(data.smallImage()),utf8(data.smallText()));
    }

    private static byte[] utf8(String text) { return text.getBytes(StandardCharsets.UTF_8); }

    static native void pump();
    static native boolean needsPump();
    static native void authorize(long id);
    static native int authState();
    static native int connectionState();
    private static native String status();
    static native void connect(long id);
    private static native boolean publishNative(byte[] name, byte[] details, byte[] state, long start, byte[] image, int type,long end,byte[] largeText,byte[] smallImage,byte[] smallText);
    static native int takeResult();
    static native void onlineStatus(int status);
    static native void disconnect();
    private static native void forget();
    private static native void restore(long id, String refresh);
    private static native String refreshKey();
    private static native boolean takeSessionChanged();
}
