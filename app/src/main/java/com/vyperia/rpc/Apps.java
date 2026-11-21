package com.vyperia.rpc;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class Apps {
    record App(String pkg, String name, boolean game) {}

    private Apps() {}

    static boolean excluded(Context ctx, String pkg) {
        return pkg == null || pkg.isEmpty() || pkg.equals(ctx.getPackageName())
            || pkg.equals("com.vyperia.rpc") || pkg.equals("com.vyperia.rpc.preview")
            || pkg.equals("com.discord") || pkg.equals("com.android.systemui");
    }

    static List<App> list(Context ctx) {
        PackageManager pm = ctx.getPackageManager();
        List<App> apps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (ResolveInfo info : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ApplicationInfo app = info.activityInfo.applicationInfo;
            if (excluded(ctx, app.packageName) || !seen.add(app.packageName)) continue;
            apps.add(new App(app.packageName, app.loadLabel(pm).toString(), game(app)));
        }
        apps.sort(Comparator.comparing(App::name, String.CASE_INSENSITIVE_ORDER).thenComparing(App::pkg));
        return apps;
    }

    static boolean game(ApplicationInfo app) {
        return app.category == ApplicationInfo.CATEGORY_GAME || (app.flags & ApplicationInfo.FLAG_IS_GAME) != 0
            || app.packageName.equals("com.roblox.client") || app.packageName.equals("com.roblox.client.vng");
    }

    static boolean tracked(Context ctx, SharedPreferences p, String pkg) {
        if (excluded(ctx, pkg) || p.getStringSet("deny", Collections.emptySet()).contains(pkg)) return false;
        if (p.getStringSet("allow", Collections.emptySet()).contains(pkg)) return true;
        if (!p.getBoolean("auto", true)) return false;
        try { return game(ctx.getPackageManager().getApplicationInfo(pkg, 0)); }
        catch (PackageManager.NameNotFoundException ignored) { return false; }
    }

    static String name(Context ctx, String pkg) {
        if (pkg.isEmpty()) return "";
        PackageManager pm = ctx.getPackageManager();
        try { return pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString(); }
        catch (PackageManager.NameNotFoundException ignored) { return pkg; }
    }

    static Drawable icon(Context ctx, String pkg) {
        if (!pkg.isEmpty()) try { return ctx.getPackageManager().getApplicationIcon(pkg); }
        catch (PackageManager.NameNotFoundException ignored) {}
        return ctx.getDrawable(R.drawable.ic_rpc);
    }
}
