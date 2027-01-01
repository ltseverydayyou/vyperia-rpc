package com.vyperia.rpc;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Bitmap;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private static final int BG = 0xff10131c, BAR = 0xff171b27, PANEL = 0xff1c2130, FIELD = 0xff252c3e,
        BORDER = 0xff343e55, WHITE = 0xffeef2ff, MUTED = 0xffaab5cd, BLUE = 0xffb4baff, PRIMARY = 0xff8e9afa,
        LIVE = 0xff78d5aa, WARN = 0xffffbd8d;
    private static final int ACTIVITY = 0, APPS = 1, CONNECTION = 2, EXPORT = 41;
    private static final String[] PAGES = {"Activity", "Apps", "Connection"};
    private static final String[] TYPES = {"Playing", "Listening", "Watching", "Competing"};
    private static final int[] TYPE_IDS = {0, 2, 3, 5};
    private static final String[] ONLINE = {"Leave status alone", "Online", "Idle", "Do not disturb", "Invisible"};
    private static final String[] GRACE = {"Clear on exit", "15 seconds", "30 seconds", "2 minutes", "5 minutes"};
    private static final int[] GRACE_SEC = {0, 15, 30, 120, 300};

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private SharedPreferences prefs;
    private IconResolver previewIcons;
    private final PreviewArt art = new PreviewArt();
    private LinearLayout shell, work, nav, page;
    private boolean wide, keyboard, sdk;
    private int screen;
    private long pageKey;
    private List<Apps.App> catalog = Collections.emptyList();
    private String searchText = "", previewPkg = "", exportPkg = "", drawnIcon = "";
    private boolean imageMissing;
    private TextView title, detail, state, elapsed, iconStatus, pulse, transportStatus, accountStatus;
    private Button run, reset, reconnect, linkButton;
    private boolean waitingForUsage;
    private ImageView picture;

    @Override protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        prefs = getSharedPreferences(Monitor.PREF, MODE_PRIVATE);
        previewIcons = new IconResolver(this, prefs);
        sdk = SocialNative.available(this);
        if (sdk) {
            SocialNative.init(this);
            if (!prefs.contains("connectionMode") && !prefs.contains("rpcConsentV1"))
                prefs.edit().putString("connectionMode", "standalone").apply();
        }
        previewPkg = prefs.getString("previewPkg", "");
        if (saved != null) {
            screen = saved.getInt("screen", ACTIVITY);
            previewPkg = saved.getString("preview", "");
            exportPkg = saved.getString("export", "");
            searchText = saved.getString("search", "");
        }

        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        getWindow().getDecorView().setSystemUiVisibility(0);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else {
            getWindow().setStatusBarColor(BG);
            getWindow().setNavigationBarColor(BAR);
        }

        shell = column();
        shell.setBackgroundColor(BG);
        shell.setFocusableInTouchMode(true);
        LinearLayout header = row();
        header.setBackgroundColor(BG);
        header.setPadding(dp(16), dp(8), dp(16), dp(8));
        ImageView mark = icon("pulse", BLUE);
        mark.setPadding(dp(8), dp(8), dp(8), dp(8));
        mark.setBackground(shape(FIELD, 10, BORDER));
        header.addView(mark, lp(40, 40));
        TextView name = text("Vyperia RPC", 21, WHITE, true);
        name.setPadding(dp(11), 0, 0, 0);
        header.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        shell.addView(header, lp(-1, 57));
        line(shell);
        work = column();
        shell.addView(work, new LinearLayout.LayoutParams(-1, 0, 1));
        page = column();
        nav = row();
        nav.setBackgroundColor(BAR);
        work.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL) v.post(this::arrange);
        });
        if (Build.VERSION.SDK_INT >= 30) shell.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            Insets ime = insets.getInsets(WindowInsets.Type.ime());
            view.setPadding(bars.left, bars.top, bars.right, Math.max(bars.bottom, ime.bottom));
            keyboard = insets.isVisible(WindowInsets.Type.ime());
            showNav();
            return insets;
        });
        setContentView(shell);
        arrange();
        render();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("screen", screen);
        state.putString("preview", previewPkg);
        state.putString("export", exportPkg);
        state.putString("search", searchText);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        if (screen == APPS) render();
        if (waitingForUsage) {
            waitingForUsage = false;
            if (Monitor.allowed(this)) startOrStop();
        }
        main.removeCallbacks(refresh);
        main.post(refresh);
    }

    @Override protected void onPause() {
        main.removeCallbacks(refresh);
        super.onPause();
    }

    @Override protected void onDestroy() {
        main.removeCallbacksAndMessages(null);
        previewIcons.close();
        io.shutdown();
        super.onDestroy();
    }

    private void arrange() {
        boolean rails = work.getWidth() == 0 ? getResources().getConfiguration().screenWidthDp >= 650 : work.getWidth() >= dp(650);
        if (work.getChildCount() > 0 && wide == rails) return;
        wide = rails;
        work.removeAllViews();
        work.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        if (wide) {
            work.addView(nav, lp(142, -1));
            work.addView(page, new LinearLayout.LayoutParams(0, -1, 1));
        } else {
            work.addView(page, new LinearLayout.LayoutParams(-1, 0, 1));
            line(work);
            work.addView(nav, lp(-1, -2));
        }
        drawNav();
    }

    private void drawNav() {
        nav.removeAllViews();
        nav.setOrientation(wide ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
        nav.setPadding(dp(6), dp(6), dp(6), dp(6));
        for (int i = 0; i < PAGES.length; i++) {
            int target = i;
            boolean selected = i == screen;
            LinearLayout entry = wide ? row() : column();
            entry.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
            entry.setPadding(dp(wide ? 10 : 0), 0, dp(wide ? 8 : 0), 0);
            entry.setBackground(ripple(selected ? FIELD : BAR, 9, selected ? BORDER : 0));
            entry.setSelected(selected);
            ImageView glyph = icon(new String[]{"pulse", "grid", "link"}[i], selected ? BLUE : MUTED);
            glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            entry.addView(glyph, lp(21, 21));
            TextView caption = text(PAGES[i], wide ? 13 : 11, selected ? WHITE : MUTED, selected);
            caption.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
            caption.setPadding(dp(wide ? 8 : 0), dp(wide ? 0 : 3), 0, 0);
            caption.setSingleLine(true);
            caption.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            entry.addView(caption, wide ? new LinearLayout.LayoutParams(0, -2, 1) : lp(-1, -2));
            entry.setContentDescription(PAGES[i]);
            entry.setOnClickListener(v -> {
                if (screen == target) return;
                screen = target;
                render();
            });
            LinearLayout.LayoutParams params = wide ? lp(-1, 52) : new LinearLayout.LayoutParams(0, dp(54), 1);
            if (wide) params.bottomMargin = dp(4);
            else params.leftMargin = dp(2);
            nav.addView(entry, params);
        }
        showNav();
    }

    private void showNav() { nav.setVisibility(!wide && keyboard ? View.GONE : View.VISIBLE); }

    private void render() {
        ++pageKey;
        page.removeAllViews();
        title = detail = state = elapsed = iconStatus = pulse = transportStatus = accountStatus = null;
        picture = null;
        run = reset = reconnect = linkButton = null;
        drawnIcon = "";
        imageMissing = false;
        drawNav();
        if (screen == APPS) apps();
        else if (screen == CONNECTION) connection(scrolling());
        else activity(scrolling());
        page.setFocusableInTouchMode(true);
        page.requestFocus();
        update();
    }

    private LinearLayout scrolling() {
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        scroll.setBackgroundColor(BG);
        page.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout contents = column();
        contents.setPadding(dp(16), dp(13), dp(16), dp(22));
        scroll.addView(contents);
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            contents.setAlpha(.72f);
            contents.setTranslationY(dp(5));
            contents.animate().alpha(1f).translationY(0f).setDuration(175).setInterpolator(new DecelerateInterpolator()).start();
        }
        return contents;
    }

    private void activity(LinearLayout body) {
        heading(body, "Activity preview");
        LinearLayout live = panel(body);
        LinearLayout identity = row();
        picture = new ImageView(this);
        picture.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        picture.setBackground(shape(FIELD, 12, BORDER));
        picture.setPadding(dp(8), dp(8), dp(8), dp(8));
        identity.addView(picture, lp(67, 67));
        LinearLayout words = column();
        words.setPadding(dp(12), 0, 0, 0);
        title = text("", 17, WHITE, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        detail = text("", 14, WHITE, false);
        state = text("", 13, MUTED, false);
        elapsed = text("", 12, BLUE, false);
        words.addView(title);
        words.addView(detail);
        words.addView(state);
        words.addView(elapsed);
        identity.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        live.addView(identity);
        gap(live, 12);
        iconStatus = text("", 12, MUTED, false);
        live.addView(iconStatus);
        gap(live, 9);
        line(live);
        gap(live, 9);
        pulse = text("", 14, BLUE, true);
        transportStatus = text("", 12, MUTED, false);
        live.addView(pulse);
        live.addView(transportStatus);
        gap(live, 11);
        LinearLayout actions = row();
        run = action(actions, "Start activity", true, this::startOrStop);
        Button preview = action(actions, "Preview app", false, this::pickPreview);
        preview.setEnabled(!RpcPrefs.manual(prefs));
        preview.setAlpha(preview.isEnabled() ? 1f : .5f);
        live.addView(actions);

        heading(body, "Customize");
        LinearLayout controls = panel(body);
        boolean manual = RpcPrefs.manual(prefs);
        option(controls, "Activity source", manual ? "Manual activity" : "Follow tracked apps",
            () -> choose("Activity source", new String[]{"Follow tracked apps", "Manual activity"}, manual ? 1 : 0, i -> {
                prefs.edit().putString("activityMode", i == 1 ? RpcPrefs.MANUAL : RpcPrefs.FOLLOW).apply();
                render();
            }));
        if (manual) option(controls, "Manual activity name", RpcPrefs.name(prefs),
            () -> edit("Manual activity name", "manualName", RpcPrefs.name(prefs), 80, false));
        int style = index(TYPE_IDS, prefs.getInt("activityType", 0));
        option(controls, "Activity type", TYPES[style], () -> choose("Activity type", TYPES, style, value -> {
            prefs.edit().putInt("activityType", TYPE_IDS[value]).apply();
            render();
        }));
        option(controls, "Details", summary(RpcPrefs.format(prefs, "Details")), () -> template("Details"));
        option(controls, "State", summary(RpcPrefs.format(prefs, "State")), () -> template("State"));
        option(controls, "Phone name", RpcPrefs.fields(this, prefs, "").phone(),
            () -> edit("Phone name", "phoneName", prefs.getString("phoneName", ""), 80, true));
        option(controls, "Large image", modeLabel(prefs.getString("iconMode", RpcPrefs.DEFAULT)), () -> chooseIcon(""));
        if (manual && prefs.getString("iconMode", RpcPrefs.DEFAULT).equals(RpcPrefs.INSTALLED)) {
            String pkg = prefs.getString("manualIconPkg", "");
            String app = Apps.name(this, pkg);
            option(controls, "App for manual icon", app.isEmpty() ? "Choose an installed app" : app, () ->
                pickApp("Choose icon from app", selected -> {
                    prefs.edit().putString("manualIconPkg", selected).apply();
                    render();
                }));
        }
        gap(controls, 6);
        toggle(controls, "Show elapsed time", prefs.getBoolean("showTimer", true), on -> prefs.edit().putBoolean("showTimer", on).apply());
        reset = action(controls, "Reset elapsed time", false, () -> service(Monitor.RESET_TIMER));
        heading(body, "Detailed activity (optional)");
        LinearLayout smart=panel(body);
        smart.addView(text("Share richer activity only for the apps you enable here. Details can be visible to Discord viewers when activity sharing is running. Manual activities are unchanged.",12,MUTED,false));
        toggle(smart,"Roblox game and creator (root)",prefs.getBoolean("detailRoblox",false),on->prefs.edit().putBoolean("detailRoblox",on).apply());
        toggle(smart,"Roblox in-game rich presence (BloxstrapRPC)",prefs.getBoolean("detailRobloxRpc",false),on->{prefs.edit().putBoolean("detailRobloxRpc",on).putBoolean("detailRoblox",on||prefs.getBoolean("detailRoblox",false)).apply();render();});
        smart.addView(text("Optional: games can supply custom Discord activity text, timers and artwork. Only enabled activity is shared.",12,MUTED,false));
        if(prefs.getBoolean("detailRobloxRpc",false))toggle(smart,"Use Roblox game and map artwork",prefs.getBoolean("detailRobloxArtwork",true),on->prefs.edit().putBoolean("detailRobloxArtwork",on).apply());
        action(smart,"Test Roblox locally",false,this::testRobloxDetails);
        toggle(smart,"TikTok creator, caption and sound",prefs.getBoolean("detailTikTok",false),on->prefs.edit().putBoolean("detailTikTok",on).apply());
        option(smart,"TikTok Accessibility access",TikTokDetails.connected()?"Connected":"Optional permission needed",()->startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        toggle(smart,"Media title and artist",prefs.getBoolean("detailMedia",false),on->prefs.edit().putBoolean("detailMedia",on).apply());
        option(smart,"Media session access",MediaDetails.connected()?"Connected":"Optional notification access needed",()->startActivity(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)));
        toggle(smart,"Use public activity artwork",prefs.getBoolean("detailArtwork",false),on->prefs.edit().putBoolean("detailArtwork",on).apply());
        gap(smart,6);
        smart.addView(text("Local preview can collect the visible TikTok feed without starting Discord activity. Turn it off when finished.",12,MUTED,false));
        toggle(smart,"Allow local TikTok preview",prefs.getBoolean("detailLocalPreview",false),on->prefs.edit().putBoolean("detailLocalPreview",on).apply());
        action(smart,"Show local detected details",false,this::previewSmartDetails);
        smart.addView(text(prefs.getString("detailStatus","No detailed activity detected"),12,MUTED,false));

    }

    private void testRobloxDetails() {
        Toast.makeText(this,"Checking the local Roblox game log...",Toast.LENGTH_SHORT).show();
        new Thread(()->{
            RobloxDetails.Result r=new RobloxDetails().read(prefs.getBoolean("detailRobloxRpc",false),RpcPrefs.robloxArtwork(prefs,"com.roblox.client"));
            runOnUiThread(()->{
                if(isFinishing()||isDestroyed())return;
                SmartDetail d=r.detail();
                String msg=r.status();
                if(d!=null){Presence preview=d.decorate(new Presence("Roblox","","",d.startSeconds(),d.image(),0),RpcPrefs.robloxArtwork(prefs,"com.roblox.client")||!prefs.getBoolean("detailRobloxRpc",false)&&prefs.getBoolean("detailArtwork",false),prefs.getBoolean("showTimer",true));msg+="\n\n"+preview.details()+"\n"+preview.state()+"\nArtwork: "+(preview.image().isEmpty()?"Default icon":preview.image().equals(d.image())?"Game icon":"Map image");}
                msg+="\n\nLocal preview only. Nothing was published.";
                new AlertDialog.Builder(this).setTitle("Roblox game detection").setMessage(msg).setPositiveButton("OK",null).show();
            });
        }).start();
    }

    private void previewSmartDetails() {
        SmartDetail t=prefs.getBoolean("detailTikTok",false)?TikTokDetails.preview():null;
        SmartDetail m=prefs.getBoolean("detailMedia",false)?MediaDetails.read(this,null):null;
        String tText=t==null?"TikTok: no fresh accessible feed details.":"TikTok: "+t.title()+"\nBy "+t.creator();
        String mText=m==null?"Media: no active accessible media session.":"Media: "+m.title()+"\nBy "+m.creator();
        new AlertDialog.Builder(this).setTitle("Local preview - not published").setMessage(tText+"\n\n"+mText).setPositiveButton("OK",null).show();
    }

    private void connection(LinearLayout body) {
        heading(body, "Discord connection");
        LinearLayout card = panel(body);
        boolean standalone = Monitor.standalone(prefs);
        option(card, "Connection method", standalone ? "Discord account" : "Discord app on this phone", () -> {
            String[] choices = sdk ? new String[]{"Discord app on this phone", "Discord account"} : new String[]{"Discord app on this phone"};
            choose("Connect through", choices, standalone && sdk ? 1 : 0, i -> {
                prefs.edit().putString("connectionMode", i == 1 ? "standalone" : "local").apply();
                render();
            });
        });
        transportStatus = text("", 13, MUTED, false);
        card.addView(transportStatus);
        gap(card, 10);
        if (standalone && sdk) {
            accountStatus = text("", 14, BLUE, true);
            card.addView(accountStatus);
            gap(card, 8);
            LinearLayout actions = row();
            linkButton = action(actions, "Link Discord", true, this::linkDiscord);
            action(actions, "Disconnect account", false, () -> {
                if (Monitor.running) { toast("Stop the current activity first."); return; }
                SocialNative.unlink(this);
                render();
            });
            card.addView(actions);
            toggle(card, "Remember this Discord link", prefs.getBoolean("rememberDiscord", true), on -> {
                SocialNative.remember(this, on);
                update();
            });
            int online = Math.max(0, Math.min(ONLINE.length - 1, prefs.getInt("socialStatus", -1) + 1));
            option(card, "Discord online status", ONLINE[online], () -> choose("Discord online status", ONLINE, online, i -> {
                prefs.edit().putInt("socialStatus", i - 1).apply();
                render();
            }));
            card.addView(text("Discord uses the registered application name. Your activity text and icon appear below it.", 12, MUTED, false));
        } else {
            long id = Monitor.localId(this, prefs);
            option(card, "Discord application ID", id == 0 ? "Add an application ID" : Long.toString(id), this::applicationId);
            option(card, "Discord Developer Portal", "Applications and activity assets",
                () -> openUrl("https://discord.com/developers/applications"));
            card.addView(text("Local mode uses the signed-in Discord app on this phone.", 12, MUTED, false));
        }
        gap(card, 9);
        reconnect = action(card, "Reconnect activity", false, () -> service(Monitor.RESTART));

        heading(body, "Background");
        LinearLayout background = panel(body);
        toggle(background, "Pause activity while locked", prefs.getBoolean("pauseOnLock", true),
            on -> prefs.edit().putBoolean("pauseOnLock", on).apply());
        toggle(background, "Resume if Android restarts the service", prefs.getBoolean("restart", false), on -> {
            prefs.edit().putBoolean("restart", on).apply();
            if (Monitor.running) service(null);
        });
        PowerManager power = getSystemService(PowerManager.class);
        option(background, "Battery optimization", power.isIgnoringBatteryOptimizations(getPackageName()) ? "Unrestricted" : "Managed by Android",
            this::batterySettings);
        option(background, "App settings", "Notifications and background access", () ->
            launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName()))));

        heading(body, "Sharing and privacy");
        LinearLayout privacy = panel(body);
        toggle(privacy, "Host installed icons for Discord", prefs.getBoolean("iconUploadConsent", false), on -> {
            if (on) allowIcons(this::render, this::render);
            else {
                prefs.edit().putBoolean("iconUploadConsent", false).putBoolean("iconAltConsent", false).apply();
                render();
            }
        });
        toggle(privacy, "Use alternative icon host (TempFile)", prefs.getBoolean("iconAltConsent", false), on -> {
            if (on) new AlertDialog.Builder(this).setTitle("Use TempFile for installed icons?")
                .setMessage("TempFile receives only the selected app’s PNG and normal connection information. The public image expires after 48 hours. Litterbox remains a fallback.")
                .setPositiveButton("Enable", (d, i) -> {
                    prefs.edit().putBoolean("iconUploadConsent", true).putBoolean("iconAltConsent", true).apply();
                    render();
                }).setNegativeButton("Cancel", (d, i) -> render()).setOnCancelListener(d -> render()).show();
            else {
                prefs.edit().putBoolean("iconAltConsent", false).apply();
                render();
            }
        });
        option(privacy, "Privacy policy", "Activity data and icon hosting", () -> readAsset("Privacy.txt", "Privacy policy"));
        option(privacy, "SDK license notices", "Discord Social SDK and dependencies",
            () -> readAsset("Discord-SDK-Notices.txt", "SDK license notices"));
    }

    private void apps() {
        LinearLayout top = column();
        top.setPadding(dp(15), dp(10), dp(15), dp(9));
        heading(top, "Tracked apps");
        toggle(top, "Detect games automatically", prefs.getBoolean("auto", true), on -> {
            prefs.edit().putBoolean("auto", on).apply();
            render();
        });
        int grace = index(GRACE_SEC, prefs.getInt("backgroundGrace", 30));
        option(top, "Background grace period", GRACE[grace], () ->
            choose("Keep activity when switching apps", GRACE, grace, i -> {
                prefs.edit().putInt("backgroundGrace", GRACE_SEC[i]).apply();
                render();
            }));
        if (!Monitor.allowed(this)) action(top, "Grant usage access", false, () -> launch(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        EditText search = field(searchText, "Search installed apps", 100);
        top.addView(search, lp(-1, 46));
        page.addView(top, lp(-1, -2));

        ListView list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(BORDER));
        list.setDividerHeight(dp(1));
        list.setClipToPadding(false);
        list.setPadding(dp(15), 0, dp(15), dp(10));
        page.addView(list, new LinearLayout.LayoutParams(-1, 0, 1));
        CatalogAdapter adapter = new CatalogAdapter();
        list.setAdapter(adapter);
        adapter.filter(searchText);
        list.setOnItemClickListener((parent, v, i, id) -> appOptions(adapter.getItem(i)));
        search.addTextChangedListener(watcher(value -> {
            searchText = value;
            adapter.filter(value);
        }));
        loadApps(() -> adapter.filter(searchText));
    }

    private void loadApps(Runnable loaded) {
        long key = pageKey;
        io.execute(() -> {
            List<Apps.App> apps = Apps.list(this);
            main.post(() -> {
                if (isDestroyed() || key != pageKey) return;
                catalog = apps;
                loaded.run();
            });
        });
    }

    private final class CatalogAdapter extends BaseAdapter {
        private final List<Apps.App> shown = new ArrayList<>();

        void filter(String text) {
            String query = text.trim().toLowerCase(Locale.ROOT);
            shown.clear();
            for (Apps.App app : catalog) if (app.name().toLowerCase(Locale.ROOT).contains(query)
                || app.pkg().toLowerCase(Locale.ROOT).contains(query)) shown.add(app);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return shown.size(); }
        @Override public Apps.App getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int i, View old, ViewGroup parent) {
            AppRow row = old instanceof AppRow ? (AppRow) old : new AppRow();
            row.bind(getItem(i));
            return row;
        }
    }

    private final class AppRow extends LinearLayout {
        final ImageView image;
        final TextView name, rule;

        AppRow() {
            super(MainActivity.this);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(dp(12), dp(8), dp(9), dp(8));
            setBackground(ripple(PANEL, 0, 0));
            image = new ImageView(MainActivity.this);
            addView(image, lp(40, 40));
            LinearLayout words = column();
            words.setPadding(dp(11), 0, dp(4), 0);
            name = text("", 14, WHITE, true);
            rule = text("", 12, MUTED, false);
            words.addView(name);
            words.addView(rule);
            addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            addView(icon("next", MUTED), lp(19, 19));
        }

        void bind(Apps.App app) {
            image.setImageDrawable(Apps.icon(MainActivity.this, app.pkg()));
            name.setText(app.name());
            Set<String> excluded = prefs.getStringSet("deny", Collections.emptySet());
            Set<String> selected = prefs.getStringSet("allow", Collections.emptySet());
            String text = excluded.contains(app.pkg()) ? "Excluded" : selected.contains(app.pkg()) ? "Tracked"
                : app.game() && prefs.getBoolean("auto", true) ? "Automatic game" : "Available to track";
            if (!RpcPrefs.iconOverride(prefs, app.pkg()).isEmpty()) text += " · Image override";
            rule.setText(text);
        }
    }

    private void appOptions(Apps.App app) {
        String pkg = app.pkg();
        new AlertDialog.Builder(this).setTitle(app.name()).setItems(new String[]{
            "Track this app", "Exclude this app", "Follow automatic detection", "Activity image", "Export installed icon", "Use in preview"
        }, (dialog, i) -> {
            if (i <= 2) {
                Set<String> allow = new HashSet<>(prefs.getStringSet("allow", Collections.emptySet()));
                Set<String> deny = new HashSet<>(prefs.getStringSet("deny", Collections.emptySet()));
                allow.remove(pkg);
                deny.remove(pkg);
                if (i == 0) allow.add(pkg);
                if (i == 1) deny.add(pkg);
                prefs.edit().putStringSet("allow", allow).putStringSet("deny", deny).apply();
                render();
            } else if (i == 3) chooseIcon(pkg);
            else if (i == 4) exportIcon(pkg);
            else {
                previewPkg = pkg;
                prefs.edit().putString("previewPkg", pkg).apply();
                screen = ACTIVITY;
                render();
            }
        }).setNegativeButton("Cancel", null).show();
    }

    private void pickPreview() {
        pickApp("Preview an app", pkg -> {
            previewPkg = pkg;
            prefs.edit().putString("previewPkg", pkg).apply();
            update();
        });
    }

    private void pickApp(String title, Consumer<String> selected) {
        loadApps(() -> {
            if (catalog.isEmpty()) { toast("No installed apps found."); return; }
            LinearLayout panel = column();
            panel.setPadding(dp(15), dp(8), dp(15), 0);
            EditText query = field("", "Find an app", 100);
            panel.addView(query, lp(-1, 43));
            ListView list = new ListView(this);
            CatalogAdapter adapter = new CatalogAdapter();
            list.setAdapter(adapter);
            adapter.filter("");
            query.addTextChangedListener(watcher(adapter::filter));
            int height = Math.max(125, Math.min(330, getResources().getConfiguration().screenHeightDp / 2));
            panel.addView(list, lp(-1, height));
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle(title).setView(panel)
                .setNegativeButton("Cancel", null).create();
            list.setOnItemClickListener((p, v, i, id) -> {
                String pkg = adapter.getItem(i).pkg();
                dialog.dismiss();
                selected.accept(pkg);
            });
            query.clearFocus();
            dialog.show();
            if (dialog.getWindow() != null) dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        });
    }

    private void chooseIcon(String pkg) {
        boolean perApp = !pkg.isEmpty();
        String[] base = {"Discord application icon", "Installed app icon", "Hosted image or Discord asset"};
        String[] choices = perApp ? new String[]{"Use activity default", base[0], base[1], base[2]} : base;
        String rule = RpcPrefs.iconOverride(prefs, pkg);
        String mode = RpcPrefs.iconMode(prefs, pkg);
        int source = mode.equals(RpcPrefs.INSTALLED) ? 1 : mode.equals(RpcPrefs.CUSTOM) ? 2 : 0;
        int pos = perApp ? rule.isEmpty() ? 0 : source + 1 : source;
        choose(perApp ? Apps.name(this, pkg) + " · Activity image" : "Large activity image", choices, pos, n -> {
            int i = perApp ? n - 1 : n;
            if (i < 0) {
                prefs.edit().remove("icon:" + pkg).remove("launcherIcon:"+pkg).apply();
                render();
            } else if (i == 2) customImage(pkg);
            else if (perApp && i == 1) chooseLauncherIcon(pkg);
            else {
                Runnable save = () -> {
                    SharedPreferences.Editor edit=prefs.edit().putString(perApp ? "icon:" + pkg : "iconMode", i == 1 ? RpcPrefs.INSTALLED : RpcPrefs.DEFAULT);
                    if(perApp)edit.remove("launcherIcon:"+pkg);
                    edit.apply();
                    render();
                };
                if (i == 1 && !prefs.getBoolean("iconUploadConsent", false)) allowIcons(save, () -> {});
                else save.run();
            }
        });
    }

    private void chooseLauncherIcon(String pkg) {
        List<LauncherIcons.Choice> variants=LauncherIcons.choices(this,pkg);
        LinearLayout panel=column();
        panel.setPadding(dp(16),dp(8),dp(16),dp(8));
        TextView hint=text("Follow the icon selected in the app, or use one of its built-in variants only in Discord. This does not change the app's launcher settings.",12,MUTED,false);
        panel.addView(hint);
        String selected=RpcPrefs.launcherIcon(prefs,pkg);
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("App icon - "+Apps.name(this,pkg)).setView(panel).setNegativeButton("Cancel",null).create();
        Consumer<String> save=component->{
            dialog.dismiss();
            Runnable apply=()->{
                prefs.edit().putString("icon:"+pkg,RpcPrefs.INSTALLED)
                    .putString("launcherIcon:"+pkg,component).apply();
                drawnIcon="";
                render();
            };
            if(!prefs.getBoolean("iconUploadConsent",false))allowIcons(apply,()->{});
            else apply.run();
        };
        ScrollView scroll=new ScrollView(this);
        LinearLayout rows=column();
        scroll.addView(rows);
        panel.addView(scroll,lp(-1,Math.min(300,Math.max(100,50*(variants.size()+1)))));
        LauncherIcons.Choice active=LauncherIcons.current(this,pkg);
        launcherIconRow(rows,pkg,active,"Follow selected launcher icon",active.label(),selected.isEmpty(),()->save.accept(""));
        for(LauncherIcons.Choice variant:variants){
            launcherIconRow(rows,pkg,variant,variant.label(),variant.enabled()?"Currently enabled":"Built-in alternate",selected.equals(variant.component()),()->save.accept(variant.component()));
        }
        dialog.show();
    }

    private void launcherIconRow(LinearLayout parent,String pkg,LauncherIcons.Choice choice,String label,String caption,boolean selected,Runnable action) {
        LinearLayout item=row();
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(6),dp(5),dp(6),dp(5));
        ImageView image=new ImageView(this);
        image.setImageDrawable(LauncherIcons.drawable(this,pkg,choice));
        item.addView(image,lp(42,42));
        LinearLayout words=column();
        words.setPadding(dp(10),0,0,0);
        words.addView(text(label,14,WHITE,true));
        words.addView(text(caption,12,MUTED,false));
        item.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        if(selected)item.addView(text("Selected",12,BLUE,true));
        item.setBackground(ripple(PANEL,dp(8),0));
        item.setOnClickListener(v->action.run());
        parent.addView(item,lp(-1,52));
    }

    private void customImage(String pkg) {
        EditText value = field(RpcPrefs.iconReference(prefs, pkg), "HTTPS URL or asset key", 512);
        showInput("Activity image", "Use a public HTTPS image or an asset key from your Discord application.", value, text -> {
            String ref = RpcPrefs.safeImage(text);
            if (ref.isEmpty()) { toast("Enter a public HTTPS URL or a Discord asset key."); return; }
            if (pkg.isEmpty()) prefs.edit().putString("image", ref).putString("iconMode", RpcPrefs.CUSTOM).apply();
            else prefs.edit().putString("icon:" + pkg, "image:" + ref).remove("launcherIcon:"+pkg).apply();
            render();
        });
    }

    private void allowIcons(Runnable allow, Runnable cancel) {
        new AlertDialog.Builder(this).setTitle("Use installed icons on Discord?")
            .setMessage("Vyperia can send the selected app’s 256 px PNG to TempFile (48 hours) or Litterbox (72 hours) so Discord can load it. The image is public to anyone with the link.")
            .setPositiveButton("Enable icon hosting", (d, i) -> {
                prefs.edit().putBoolean("iconUploadConsent", true).putBoolean("iconAltConsent", true).apply();
                allow.run();
            }).setNegativeButton("Cancel", (d, i) -> cancel.run()).setOnCancelListener(d -> cancel.run()).show();
    }

    private void exportIcon(String pkg) {
        exportPkg = pkg;
        launch(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/png")
            .putExtra(Intent.EXTRA_TITLE, pkg + "-icon.png"), EXPORT);
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        if (code != EXPORT) return;
        String pkg = exportPkg;
        exportPkg = "";
        if (result != RESULT_OK || data == null || data.getData() == null || pkg.isEmpty()) return;
        Uri dest = data.getData();
        io.execute(() -> {
            boolean ok = false;
            try {
                byte[] png = IconResolver.render(this,pkg,LauncherIcons.select(this,pkg,RpcPrefs.launcherIcon(prefs,pkg)));
                try (OutputStream out = getContentResolver().openOutputStream(dest)) {
                    if (out == null) throw new IOException("File provider unavailable");
                    out.write(png);
                    ok = true;
                }
            } catch (Exception ignored) {}
            boolean saved = ok;
            main.post(() -> { if (!isDestroyed()) toast(saved ? "Icon saved as PNG." : "Couldn’t save the icon."); });
        });
    }

    private void template(String label) {
        LinearLayout panel = column();
        panel.setPadding(dp(15), dp(10), dp(15), dp(6));
        EditText input = field(RpcPrefs.format(prefs, label), "Optional text", 300);
        input.setSelection(input.length());
        TextView output = text("", 13, BLUE, false);
        panel.addView(input, lp(-1, 46));
        gap(panel, 8);
        panel.addView(output);
        Runnable sample = () -> {
            String preview = Presence.uniqueLine(previewName(),Presence.render(input.getText().toString(), RpcPrefs.fields(this, prefs, previewName())));
            output.setText(preview.isEmpty() ? "Line hidden" : preview);
        };
        input.addTextChangedListener(watcher(x -> sample.run()));
        sample.run();
        gap(panel, 9);
        LinearLayout actions = row();
        action(actions, "Insert field", false, () -> new AlertDialog.Builder(this).setTitle("Insert into " + label.toLowerCase(Locale.ROOT))
            .setItems(RpcPrefs.LABELS, (d, i) -> {
                int start = Math.max(0, Math.min(input.getSelectionStart(), input.getSelectionEnd()));
                int end = Math.max(start, Math.max(input.getSelectionStart(), input.getSelectionEnd()));
                input.getText().replace(start, end, "{" + RpcPrefs.KEYS[i] + "}");
            }).show());
        action(actions, "Use a preset", false, () -> {
            String[] names = {"App name", "Phone name", "Android version", "Device model", "Battery level", "Hide line"};
            String[] values = {"{app}", "{phone}", "Android {android}", "{model}", "Battery {battery}", ""};
            new AlertDialog.Builder(this).setTitle("Line presets").setItems(names, (d, i) -> {
                input.setText(values[i]); input.setSelection(input.length());
            }).show();
        });
        panel.addView(actions);
        new AlertDialog.Builder(this).setTitle(label).setView(panel)
            .setPositiveButton("Save", (d, i) -> {
                prefs.edit().putString("template" + label, input.getText().toString()).apply();
                render();
            }).setNegativeButton("Cancel", null).show();
    }

    private void edit(String title, String key, String value, int limit, boolean reset) {
        EditText entry = field(value, reset ? "Use Android’s device name" : title, limit);
        showInput(title, "", entry, text -> {
            prefs.edit().putString(key, text).apply();
            render();
        });
    }

    private void applicationId() {
        long current = Monitor.localId(this, prefs);
        EditText input = field(current == 0 ? "" : Long.toString(current), "Discord application ID", 20);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        showInput("Discord application ID", "Use the ID of a Discord application you own.", input, text -> {
            if (Monitor.appId(text) == 0) { toast("Enter a valid application ID."); return; }
            prefs.edit().putString("appId", text).apply();
            render();
        });
    }

    private void linkDiscord() {
        if (Monitor.running) { toast("Stop the current activity before changing accounts."); return; }
        if (!sdk || !SocialNative.init(this)) { toast("Discord Social SDK could not initialize."); return; }
        if (SocialNative.authState() == 1) { toast("Discord authorization is already open."); return; }
        consent(() -> {
            SocialNative.authorize(SocialNative.appId(this));
            SocialNative.startPump();
            update();
        });
    }

    private void startOrStop() {
        if (Monitor.running) { service(Monitor.STOP); return; }
        if (Monitor.standalone(prefs) && (!sdk || SocialNative.authState() != 2)) {
            screen = CONNECTION;
            render();
            toast("Link Discord to start an account session.");
            return;
        }
        if (!Monitor.standalone(prefs) && Monitor.localId(this, prefs) == 0) {
            screen = CONNECTION;
            render();
            applicationId();
            return;
        }
        consent(() -> {
            if (!RpcPrefs.manual(prefs) && !Monitor.allowed(this)) {
                waitingForUsage = true;
                launch(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
                return;
            }
            service(null);
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 8);
        });
    }

    private void consent(Runnable confirmed) {
        if (prefs.getBoolean("rpcConsentV1", false)) { confirmed.run(); return; }
        new AlertDialog.Builder(this).setTitle("Share activity on Discord?")
            .setMessage("Vyperia shares your configured activity when you start it. Follow apps uses Android Usage Access to pick the activity. Confirm you meet Discord’s minimum age in your country and agree to its terms.")
            .setPositiveButton("I agree", (d, i) -> {
                prefs.edit().putBoolean("rpcConsentV1", true).apply();
                confirmed.run();
            }).setNeutralButton("Discord terms", (d, i) -> openUrl("https://discord.com/terms"))
            .setNegativeButton("Cancel", null).show();
    }

    private void service(String action) {
        try { startForegroundService(new Intent(this, Monitor.class).setAction(action)); }
        catch (RuntimeException e) { toast("Android couldn’t start activity monitoring."); }
    }

    private String previewName() {
        if (RpcPrefs.manual(prefs)) return RpcPrefs.name(prefs);
        String name = Monitor.running ? prefs.getString("detected", "") : "";
        if (name.isEmpty()) name = Apps.name(this, previewPkg);
        return name.isEmpty() ? "Selected app" : name;
    }

    private final Runnable refresh = new Runnable() {
        @Override public void run() {
            update();
            main.postDelayed(this, 700);
        }
    };

    private void update() {
        if (transportStatus != null) {
            String status = prefs.getString("rpcStatus", "Monitoring stopped");
            transportStatus.setText(status);
        }
        if (accountStatus != null && sdk) {
            accountStatus.setText(SocialNative.accountStatus());
            int auth = SocialNative.authState();
            linkButton.setText(auth == 2 ? "Link again" : auth == 1 ? "Linking…" : "Link Discord");
            linkButton.setEnabled(auth != 1);
        }
        if (reconnect != null) reconnect.setEnabled(Monitor.running);
        if (title == null) return;

        boolean manual = RpcPrefs.manual(prefs);
        String detected = Monitor.running ? prefs.getString("detected", "") : "";
        String pkg = manual ? prefs.getString("manualIconPkg", "")
            : Monitor.running && !detected.isEmpty() ? prefs.getString("detectedPkg", "") : previewPkg;
        String label = previewName();
        long start = Monitor.running ? prefs.getLong("start", 0) : 0;
        String phase = Monitor.running ? prefs.getString("publishStatus", "Starting…") : "Stopped";
        Presence example = RpcPrefs.build(this, prefs, label, start, "");
        title.setText(label);
        show(detail, detected.isEmpty() ? example.details() : prefs.getString("liveDetails", ""));
        show(state, detected.isEmpty() ? example.state() : prefs.getString("liveState", ""));
        long time = Math.max(0, System.currentTimeMillis() / 1000 - start);
        show(elapsed, !prefs.getBoolean("showTimer", true) || phase.startsWith("Paused") ? "" : start == 0 ? "Elapsed timer"
            : String.format(Locale.ROOT, "%02d:%02d:%02d elapsed", time / 3600, time / 60 % 60, time % 60));
        String mode = RpcPrefs.iconMode(prefs, pkg);
        String draw = mode.equals(RpcPrefs.INSTALLED) ? pkg : "";
        String address = mode.equals(RpcPrefs.CUSTOM) ? RpcPrefs.iconReference(prefs, pkg) : "";
        LauncherIcons.Choice choice=LauncherIcons.select(this,draw,RpcPrefs.launcherIcon(prefs,draw));
        String key = mode + "|" + draw + "|" + choice.key() + "|" + address;
        if (!drawnIcon.equals(key)) {
            drawnIcon = key;
            imageMissing = false;
            picture.setImageDrawable(LauncherIcons.drawable(this,draw,choice));
            if (address.startsWith("https://")) loadImage(key, address);
        }
        String source = Monitor.running && !detected.isEmpty() ? prefs.getString("iconStatus", "")
            : previewIcons.resolve(pkg, false, () -> {}).status();
        show(iconStatus, imageMissing ? source + " · preview unavailable" : source);
        pulse.setText(phase);
        pulse.setTextColor(phase.equals("Activity accepted") ? LIVE : phase.startsWith("Retry") ? WARN : BLUE);
        run.setText(Monitor.running ? "Stop activity" : "Start activity");
        reset.setEnabled(Monitor.running && start > 0);
        reset.setAlpha(reset.isEnabled() ? 1f : .48f);
    }

    private void loadImage(String key, String address) {
        long revision = pageKey;
        io.execute(() -> {
            Bitmap image = art.load(address);
            main.post(() -> {
                if (isDestroyed() || pageKey != revision || !drawnIcon.equals(key)) return;
                if (image == null) {
                    imageMissing = true;
                    update();
                } else picture.setImageBitmap(image);
            });
        });
    }

    private String modeLabel(String mode) {
        return mode.equals(RpcPrefs.INSTALLED) ? "Installed app icon"
            : mode.equals(RpcPrefs.CUSTOM) ? "Hosted image or Discord asset" : "Discord application icon";
    }

    private String summary(String value) { return value.isEmpty() ? "Hidden" : value; }

    private void batterySettings() {
        PowerManager power = getSystemService(PowerManager.class);
        Intent intent = power.isIgnoringBatteryOptimizations(getPackageName())
            ? new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            : new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:" + getPackageName()));
        launch(intent);
    }

    private void readAsset(String file, String title) {
        try (java.io.InputStream in = getAssets().open(file)) {
            java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int length; (length = in.read(buffer)) >= 0;) bytes.write(buffer, 0, length);
            ScrollView scroll = new ScrollView(this);
            TextView text = text(bytes.toString("UTF-8"), 13, WHITE, false);
            text.setPadding(dp(14), dp(8), dp(14), dp(8));
            scroll.addView(text);
            new AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("Done", null).show();
        } catch (IOException e) { toast("Information unavailable."); }
    }

    private void launch(Intent intent) { launch(intent, -1); }

    private void launch(Intent intent, int request) {
        try {
            if (request < 0) startActivity(intent);
            else startActivityForResult(intent, request);
        } catch (RuntimeException e) { toast("Android couldn’t open this screen."); }
    }

    private void openUrl(String address) { launch(new Intent(Intent.ACTION_VIEW, Uri.parse(address))); }

    private void choose(String title, String[] items, int active, java.util.function.IntConsumer click) {
        new AlertDialog.Builder(this).setTitle(title).setSingleChoiceItems(items, active, (dialog, n) -> {
            dialog.dismiss();
            click.accept(n);
        }).setNegativeButton("Cancel", null).show();
    }

    private void showInput(String title, String message, EditText field, Consumer<String> save) {
        LinearLayout wrap = column();
        wrap.setPadding(dp(15), dp(10), dp(15), 0);
        wrap.addView(field, lp(-1, 46));
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(title).setView(wrap)
            .setPositiveButton("Save", (d, i) -> save.accept(field.getText().toString().trim())).setNegativeButton("Cancel", null);
        if (!message.isEmpty()) dialog.setMessage(message);
        dialog.show();
    }

    private void option(LinearLayout box, String name, String value, Runnable click) {
        LinearLayout row = row();
        row.setPadding(dp(6), dp(8), dp(5), dp(8));
        row.setBackground(ripple(PANEL, 7, 0));
        LinearLayout words = column();
        words.addView(text(name, 14, WHITE, true));
        TextView info = text(value, 12, MUTED, false);
        info.setMaxLines(2);
        info.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(info);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(icon("next", MUTED), lp(18, 18));
        box.addView(row, lp(-1, -2));
        row.setOnClickListener(v -> click.run());
    }

    private void toggle(LinearLayout box, String label, boolean enabled, Consumer<Boolean> change) {
        Switch pref = new Switch(this);
        pref.setText(label);
        pref.setTextColor(WHITE);
        pref.setTextSize(14);
        pref.setChecked(enabled);
        pref.setMinHeight(dp(44));
        pref.setPadding(dp(6), dp(2), dp(5), dp(2));
        box.addView(pref, lp(-1, -2));
        pref.setOnCheckedChangeListener((button, value) -> change.accept(value));
    }

    private Button action(LinearLayout parent, String name, boolean filled, Runnable run) {
        Button button = new Button(this);
        button.setText(name);
        button.setTextSize(13);
        button.setAllCaps(false);
        button.setGravity(Gravity.CENTER);
        button.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        button.setTextColor(filled ? BG : WHITE);
        button.setBackground(ripple(filled ? PRIMARY : FIELD, 8, filled ? 0 : BORDER));
        button.setPadding(dp(9), 0, dp(9), 0);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setOnClickListener(v -> run.run());
        LinearLayout.LayoutParams params = parent.getOrientation() == LinearLayout.HORIZONTAL
            ? new LinearLayout.LayoutParams(0, dp(45), 1) : lp(-1, 45);
        if (parent.getChildCount() > 0 && parent.getOrientation() == LinearLayout.HORIZONTAL) params.leftMargin = dp(8);
        parent.addView(button, params);
        return button;
    }

    private void heading(LinearLayout body, String label) {
        TextView text = text(label, 16, WHITE, true);
        text.setPadding(dp(2), dp(5), 0, dp(8));
        body.addView(text);
    }

    private LinearLayout panel(LinearLayout body) {
        LinearLayout content = column();
        content.setBackground(shape(PANEL, 13, BORDER));
        content.setPadding(dp(14), dp(13), dp(14), dp(13));
        LinearLayout.LayoutParams params = lp(-1, -2);
        params.bottomMargin = dp(10);
        body.addView(content, params);
        return content;
    }

    private EditText field(String value, String hint, int limit) {
        EditText edit = new EditText(this);
        edit.setSingleLine(true);
        edit.setTextSize(14);
        edit.setTextColor(WHITE);
        edit.setHintTextColor(MUTED);
        edit.setBackground(shape(FIELD, 8, BORDER));
        edit.setPadding(dp(11), 0, dp(11), 0);
        edit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(limit)});
        edit.setText(value);
        edit.setHint(hint);
        return edit;
    }

    private TextWatcher watcher(Consumer<String> callback) {
        return new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence text, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence text, int start, int before, int count) { callback.accept(text.toString()); }
            @Override public void afterTextChanged(Editable text) {}
        };
    }

    private void show(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView text = new TextView(this);
        text.setText(value);
        text.setTextSize(size);
        text.setTextColor(color);
        if (bold) text.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return text;
    }

    private ImageView icon(String name, int color) {
        ImageView view = new ImageView(this);
        view.setImageDrawable(new RpcMark(name, color));
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        return view;
    }

    private GradientDrawable shape(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(dp(radius));
        if (stroke != 0) drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private RippleDrawable ripple(int color, int radius, int stroke) {
        return new RippleDrawable(ColorStateList.valueOf(0x32ffffff), shape(color, radius, stroke), null);
    }

    private void line(LinearLayout layout) {
        View divider = new View(this);
        divider.setBackgroundColor(BORDER);
        layout.addView(divider, lp(-1, 1));
    }

    private void gap(LinearLayout layout, int height) { layout.addView(new View(this), lp(1, height)); }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }

    private LinearLayout.LayoutParams lp(int width, int height) {
        return new LinearLayout.LayoutParams(width < 0 ? width : dp(width), height < 0 ? height : dp(height));
    }

    private int index(int[] values, int value) {
        for (int i = 0; i < values.length; i++) if (values[i] == value) return i;
        return 0;
    }

    private void toast(String value) { Toast.makeText(this, value, Toast.LENGTH_SHORT).show(); }

    @Override public void onBackPressed() {
        if (screen != ACTIVITY) {
            screen = ACTIVITY;
            render();
        } else super.onBackPressed();
    }
}
