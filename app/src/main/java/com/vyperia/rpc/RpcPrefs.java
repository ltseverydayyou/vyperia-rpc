package com.vyperia.rpc;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.provider.Settings;

import java.net.URI;
import java.util.Locale;

final class RpcPrefs {
    static final String FOLLOW = "follow", MANUAL = "manual";
    static final String DEFAULT = "default", INSTALLED = "auto", CUSTOM = "custom";
    static final String[] KEYS = {"app", "phone", "model", "android", "api", "battery"};
    static final String[] LABELS = {"App name", "Phone name", "Device model", "Android version", "Android API level", "Battery level"};

    private RpcPrefs() {}

    static boolean manual(SharedPreferences p) { return MANUAL.equals(p.getString("activityMode", FOLLOW)); }

    static String name(SharedPreferences p) {
        String text = Presence.limit(p.getString("manualName", "Mobile gaming"), 80);
        return text.isEmpty() ? "Mobile gaming" : text;
    }

    static String format(SharedPreferences p, String field) {
        String fallback = field.equals("Details") ? "Playing {app}" : "On Android";
        String legacy = field.toLowerCase(Locale.ROOT);
        if (p.getBoolean("customDetails", false)) fallback = p.getString(legacy, fallback);
        return p.getString("template" + field, fallback);
    }

    static Presence.Fields fields(Context ctx, SharedPreferences p, String app) {
        String phone = p.getString("phoneName", "").trim();
        if (phone.isEmpty()) {
            try { phone = Settings.Global.getString(ctx.getContentResolver(), Settings.Global.DEVICE_NAME); }
            catch (RuntimeException ignored) {}
        }
        if (phone == null || phone.trim().isEmpty()) phone = Build.MODEL;
        BatteryManager battery = ctx.getSystemService(BatteryManager.class);
        int level = battery == null ? -1 : battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        String percent = level >= 0 && level <= 100 ? level + "%" : "";
        return new Presence.Fields(app, phone, Build.MODEL, Build.VERSION.RELEASE,
            Integer.toString(Build.VERSION.SDK_INT), percent);
    }

    static Presence build(Context ctx, SharedPreferences p, String app, long start, String image) {
        return Presence.format(fields(ctx, p, app), format(p, "Details"), format(p, "State"),
            p.getBoolean("showTimer", true) ? start : 0, image, p.getInt("activityType", 0));
    }

    static String iconOverride(SharedPreferences p, String pkg) {
        return pkg.isEmpty() ? "" : p.getString("icon:" + pkg, "");
    }

    static String launcherIcon(SharedPreferences p,String pkg) {
        return pkg.isEmpty()?"":p.getString("launcherIcon:"+pkg,"");
    }
    static boolean robloxArtwork(SharedPreferences p,String pkg){return "com.roblox.client".equals(pkg)&&p.getBoolean("detailRoblox",false)&&p.getBoolean("detailRobloxRpc",false)&&p.getBoolean("detailRobloxArtwork",true);}
    static boolean preferAppImage(SharedPreferences p,String pkg) {
        return !iconOverride(p,pkg).isEmpty();
    }
    static String iconMode(SharedPreferences p, String pkg) {
        String rule = iconOverride(p, pkg);
        if (rule.equals(DEFAULT) || rule.equals(INSTALLED)) return rule;
        if (rule.startsWith("image:")) return CUSTOM;
        return p.getString("iconMode", DEFAULT);
    }

    static String iconReference(SharedPreferences p, String pkg) {
        String rule = iconOverride(p, pkg);
        return safeImage(rule.startsWith("image:") ? rule.substring(6) : p.getString("image", ""));
    }

    static String safeImage(String input) {
        String value = input.trim();
        if (value.matches("[a-zA-Z0-9_-]{1,64}")) return value;
        if (value.length() > 512) return "";
        try {
            URI address = new URI(value);
            if ("https".equalsIgnoreCase(address.getScheme()) && address.getHost() != null
                && address.getUserInfo() == null && address.getFragment() == null) {
                return "https" + value.substring(value.indexOf(':'));
            }
        } catch (Exception ignored) {}
        return "";
    }
}
