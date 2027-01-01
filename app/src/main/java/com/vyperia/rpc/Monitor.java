package com.vyperia.rpc;

import android.app.AppOpsManager;
import android.app.KeyguardManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.app.usage.UsageEvents;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class Monitor extends Service {
    static final String PREF = "rpc", STOP = "com.vyperia.rpc.STOP", CLEAR = "com.vyperia.rpc.CLEAR",
        RESTART = "com.vyperia.rpc.RESTART", RESET_TIMER = "com.vyperia.rpc.RESET_TIMER";
    static volatile boolean running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService scanWorker = Executors.newSingleThreadExecutor();
    private final ActivityTracker tracker = new ActivityTracker();
    private final PublishQueue queue = new PublishQueue();
    private SharedPreferences prefs;
    private UsageStatsManager usage;
    private IconResolver icons;
    private DetailEngine details;
    private RpcTransport rpc;
    private String mode = "", current = "", note = "";
    private long app, since, scanEnd, nextConnect, connectAt, stopAt, clearedAt;
    private int tries, epoch, scanEpoch;
    private boolean scanning, active, finishing, resume, paused, failed;
    private String lastStatus;

    static boolean allowed(Context ctx) {
        AppOpsManager mgr = ctx.getSystemService(AppOpsManager.class);
        return mgr != null && mgr.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(),
            ctx.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    static long appId(String value) {
        try {
            if (!value.trim().matches("[0-9]{17,20}")) return 0;
            return Math.max(0L, Long.parseLong(value.trim()));
        }
        catch (NumberFormatException e) { return 0; }
    }

    static boolean standalone(SharedPreferences prefs) {
        return "standalone".equals(prefs.getString("connectionMode", "local"));
    }

    static long localId(Context ctx, SharedPreferences prefs) {
        String saved = prefs.getString("appId", "");
        return saved.isEmpty() ? SocialNative.appId(ctx) : appId(saved);
    }

    @Override public void onCreate() {
        super.onCreate();
        prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        usage = getSystemService(UsageStatsManager.class);
        icons = new IconResolver(this, prefs);
        details = new DetailEngine(this,prefs);
        NotificationChannel channel = new NotificationChannel("monitor", "Discord activity", NotificationManager.IMPORTANCE_LOW);
        getSystemService(NotificationManager.class).createNotificationChannel(channel);
    }

    @Override public int onStartCommand(Intent intent, int flags, int id) {
        String action = intent == null ? null : intent.getAction();
        if (!running) {
            running = true;
            startForeground(7, notification("Preparing activity"));
        }
        if (STOP.equals(action) || CLEAR.equals(action) || RESTART.equals(action)) {
            stopSession(RESTART.equals(action));
            return START_NOT_STICKY;
        }
        if (RESET_TIMER.equals(action)) {
            if (since > 0) since = System.currentTimeMillis() / 1000;
            schedule();
            return START_NOT_STICKY;
        }
        if (!prefs.getBoolean("rpcConsentV1", false)) {
            stopWith("Review activity sharing in the app.");
            return START_NOT_STICKY;
        }
        if (intent == null && (!prefs.getBoolean("enabled", false) || !prefs.getBoolean("restart", false))) {
            stopWith("Monitoring stopped");
            return START_NOT_STICKY;
        }
        if (!RpcPrefs.manual(prefs) && !allowed(this)) {
            stopWith("Usage access is required to follow apps.");
            return START_NOT_STICKY;
        }
        if (!finishing) {
            prefs.edit().putBoolean("enabled", true).apply();
            schedule();
        }
        return prefs.getBoolean("restart", false) ? START_STICKY : START_NOT_STICKY;
    }

    private void configure(String wanted, long id) {
        int ticket = ++epoch;
        if (rpc != null) rpc.close();
        mode = wanted;
        app = id;
        active = failed = false;
        nextConnect = clearedAt = 0;
        tries = 0;
        queue.reset();
        RpcTransport.Events events = new RpcTransport.Events() {
            @Override public void status(String status) { if (ticket == epoch) connection(status); }
            @Override public void ready() {
                if (ticket != epoch) return;
                active = true;
                queue.reset();
                failed = false;
                tries = 0;
            }
            @Override public void result(RpcTransport.Receipt receipt) {
                if (ticket != epoch || !queue.waiting()) return;
                boolean clear = queue.pending() == null;
                queue.finish(receipt != RpcTransport.Receipt.ERROR, SystemClock.elapsedRealtime());
                failed = receipt == RpcTransport.Receipt.ERROR;
                if (finishing && clear && !failed) {
                    if (receipt == RpcTransport.Receipt.ACK) finish("Discord acknowledged the clear");
                    else clearedAt = SystemClock.elapsedRealtime() + 1250L;
                } else if (failed) phase("Retrying activity");
                else if (!clear) phase("Activity accepted");
            }
        };
        rpc = wanted.equals("standalone") ? new SdkRpc(this, events) : new LocalRpc(this, main, events);
    }

    private boolean setup() {
        String wanted = standalone(prefs) ? "standalone" : "local";
        long id = wanted.equals("standalone") ? SocialNative.appId(this) : localId(this, prefs);
        if (rpc == null) configure(wanted, id);
        else if (!mode.equals(wanted) || app != id) {
            if (rpc.active()) {
                stopSession(true);
                return false;
            }
            configure(wanted, id);
        }
        return true;
    }

    private void stopSession(boolean restart) {
        if (restart && !prefs.getBoolean("rpcConsentV1", false)) {
            stopWith("Review activity sharing in the app.");
            return;
        }
        if (rpc == null) {
            if (restart) {
                prefs.edit().putBoolean("enabled", true).apply();
                schedule();
            } else stopWith("Monitoring stopped");
            return;
        }
        if (finishing) {
            resume = restart;
            return;
        }
        finishing = true;
        resume = restart;
        stopAt = SystemClock.elapsedRealtime() + 13_000L;
        clearedAt = 0;
        if (!restart) prefs.edit().putBoolean("enabled", false).apply();
        queue.urgent();
        phase(restart ? "Reconnecting…" : "Clearing activity…");
        updateNotice(restart ? "Reconnecting to Discord" : "Clearing activity");
        if (!rpc.active()) {
            finish(restart ? "Reconnecting…" : "Disconnected from Discord");
            return;
        }
        rpc.prepareStop();
        schedule();
    }

    private void finish(String report) {
        finishing = false;
        ++epoch;
        if (rpc != null) rpc.close();
        rpc = null;
        queue.reset();
        active = false;
        if (resume) {
            resume = false;
            prefs.edit().putBoolean("enabled", true).apply();
            phase("Connecting…");
        } else stopWith(report);
    }

    private void stopWith(String status) {
        lastStatus = status;
        prefs.edit().putBoolean("enabled", false).putString("rpcStatus", status).apply();
        stopSelf();
    }

    private final Runnable tick = () -> {
        if (!running || lastStatus != null) return;
        try { update(); }
        catch (RuntimeException e) { phase("Monitoring error · " + e.getClass().getSimpleName()); }
        if (running && lastStatus == null) main.postDelayed(tickRunnable(), finishing ? 350 : 1400);
    };

    private Runnable tickRunnable() { return tick; }

    private void schedule() {
        main.removeCallbacks(tick);
        main.post(tick);
    }

    private void update() {
        long now = SystemClock.elapsedRealtime();
        if (finishing) {
            rpc.poll();
            if (!finishing) return;
            if (clearedAt != 0) {
                if (now >= clearedAt || !rpc.active()) finish("Clear requested · SDK session closed");
                return;
            }
            if (!rpc.active() || now >= stopAt || queue.expired(now)) {
                finish("Discord disconnected before confirming the clear");
            } else if (queue.synced(null)) finish("Discord activity is already clear");
            else if (queue.ready(null, now)) send(null, now);
            return;
        }
        if (!prefs.getBoolean("rpcConsentV1", false) || (!RpcPrefs.manual(prefs) && !allowed(this))) {
            stopSession(false);
            return;
        }
        if (!setup()) return;

        boolean manual = RpcPrefs.manual(prefs);
        PowerManager power = getSystemService(PowerManager.class);
        KeyguardManager lock = getSystemService(KeyguardManager.class);
        boolean locked = !power.isInteractive() || lock.isKeyguardLocked();
        boolean lockNow = locked && prefs.getBoolean("pauseOnLock", true);
        if (lockNow && !paused) queue.urgent();
        paused = lockNow;
        if (manual) select("@manual");
        else {
            if (current.equals("@manual")) select("");
            if (!locked) scan(current);
        }

        rpc.poll();
        boolean live = rpc.active();
        if (active && !live) {
            active = false;
            queue.reset();
        }
        if (live && queue.expired(now)) {
            rpc.close();
            active = false;
            queue.reset();
            nextConnect = now + 2500L;
            connection("Discord stopped responding · reconnecting");
            live = false;
        }
        if (!live) {
            if (app == 0) connection("Set your Discord application ID");
            else if (mode.equals("standalone") && !SocialNative.available(this)) connection("Social SDK unavailable in this build");
            else if (mode.equals("standalone") && SocialNative.authState() != 2) connection("Link Discord in Connection");
            else if (now >= nextConnect && (!rpc.connecting() || now - connectAt >= 18_000L)) {
                if (rpc.connecting()) rpc.close();
                connectAt = now;
                nextConnect = now + Math.min(60_000L, 3500L << Math.min(tries++, 4));
                rpc.connect(app);
            }
        }

        String pkg = manual ? prefs.getString("manualIconPkg", "") : current;
        String name = manual ? RpcPrefs.name(prefs) : Apps.name(this, pkg);
        SmartDetail smart=details.resolve(pkg,!manual&&!paused&&!locked&&!name.isEmpty(),()->{
            if(running&&!finishing&&lastStatus==null)schedule();
        });
        boolean robloxRpc="com.roblox.client".equals(pkg)&&prefs.getBoolean("detailRobloxRpc",false);
        boolean artwork=robloxRpc?RpcPrefs.robloxArtwork(prefs,pkg):prefs.getBoolean("detailArtwork",false)&&!RpcPrefs.preferAppImage(prefs,pkg);
        String smartImage=smart!=null&&artwork?(smart.rich()!=null&&smart.rich().large()!=null?smart.rich().large():smart.image()):"";
        IconResolver.Image icon = !smartImage.isEmpty() ? new IconResolver.Image(smartImage,"Public activity artwork")
            : name.isEmpty() ? new IconResolver.Image("", "")
            : icons.resolve(pkg, live && !paused, () -> main.post(() -> {
                if (running && !finishing && lastStatus == null) schedule();
            }));
        Presence desired = paused || name.isEmpty() ? null : RpcPrefs.build(this, prefs, name, since, icon.reference());
        if(desired!=null&&smart!=null)desired=smart.decorate(desired,artwork,prefs.getBoolean("showTimer",true));
        publishPreview(pkg, name, desired, icon.status());
        if (!live) return;
        if (queue.ready(desired, now)) send(desired, now);
        if (paused) phase("Paused while locked");
        else if (name.isEmpty()) phase("Waiting for a tracked app");
        else if (queue.synced(desired)) phase("Activity accepted");
        else if (failed) phase("Retrying activity");
        else phase("Sending activity…");
    }

    private void send(Presence data, long now) {
        queue.submit(data, now);
        if (!rpc.set(data) && queue.waiting()) {
            queue.finish(false, now);
            failed = true;
        }
    }

    private void scan(String previous) {
        if (scanning || usage == null) return;
        scanning = true;
        int ticket = scanEpoch;
        long grace = Math.max(0, Math.min(300, prefs.getInt("backgroundGrace", 30))) * 1000L;
        scanWorker.submit(() -> {
            try {
                long end = System.currentTimeMillis();
                if (end < scanEnd) { tracker.reset(); scanEnd = 0; }
                long from = scanEnd == 0 ? end - 86_400_000L : scanEnd;
                UsageEvents events = usage.queryEvents(from, end);
                if (events != null) {
                    UsageEvents.Event evt = new UsageEvents.Event();
                    while (events.hasNextEvent() && !Thread.currentThread().isInterrupted()) {
                        events.getNextEvent(evt);
                        tracker.event(evt.getPackageName(), evt.getClassName(), evt.getEventType(), evt.getTimeStamp());
                    }
                    scanEnd = end;
                }
                String chosen = tracker.select(previous, end, grace, pkg -> Apps.tracked(this, prefs, pkg));
                main.post(() -> {
                    scanning = false;
                    if (!running || scanEpoch != ticket || finishing || RpcPrefs.manual(prefs)) return;
                    if (!chosen.equals(current)) {
                        select(chosen);
                        schedule();
                    }
                });
            } catch (RuntimeException e) {
                main.post(() -> scanning = false);
            }
        });
    }

    private void select(String value) {
        if (current.equals(value)) return;
        current = value;
        since = value.isEmpty() ? 0 : System.currentTimeMillis() / 1000;
        String caption = value.equals("@manual") ? RpcPrefs.name(prefs) : Apps.name(this, value);
        updateNotice(caption.isEmpty() ? "Waiting for an app" : caption);
    }

    private void publishPreview(String pkg, String name, Presence data, String icon) {
        String detail = data == null ? "" : data.details(), state = data == null ? "" : data.state();
        long start = data == null ? 0 : data.start();
        if (pkg.equals(prefs.getString("detectedPkg", "")) && name.equals(prefs.getString("detected", ""))
            && detail.equals(prefs.getString("liveDetails", "")) && state.equals(prefs.getString("liveState", ""))
            && icon.equals(prefs.getString("iconStatus", "")) && start == prefs.getLong("start", 0)) return;
        prefs.edit().putString("detectedPkg", pkg).putString("detected", name).putString("liveDetails", detail)
            .putString("liveState", state).putString("iconStatus", icon).putLong("start", start).apply();
    }

    private void phase(String text) {
        if (!text.equals(prefs.getString("publishStatus", ""))) prefs.edit().putString("publishStatus", text).apply();
    }

    private void connection(String text) {
        if (!text.equals(prefs.getString("rpcStatus", ""))) prefs.edit().putString("rpcStatus", text).apply();
        if (rpc != null && !rpc.active()) phase("Connecting");
    }

    private Notification notification(String text) {
        PendingIntent open = PendingIntent.getActivity(this, 1, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop = PendingIntent.getService(this, 2, new Intent(this, Monitor.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this, "monitor").setSmallIcon(R.drawable.ic_rpc).setContentTitle("Vyperia RPC")
            .setContentText(text).setContentIntent(open).addAction(new Notification.Action.Builder(null, "Stop", stop).build())
            .setOnlyAlertOnce(true).setOngoing(true).build();
    }

    private void updateNotice(String text) {
        if (note.equals(text)) return;
        note = text;
        getSystemService(NotificationManager.class).notify(7, notification(text));
    }

    @Override public void onDestroy() {
        running = false;
        ++epoch;
        ++scanEpoch;
        main.removeCallbacksAndMessages(null);
        scanWorker.shutdownNow();
        if (rpc != null) {
            if (rpc.active() && !queue.waiting()) rpc.set(null);
            rpc.close();
        }
        if (icons != null) icons.close();
        if(details!=null)details.close();
        publishPreview("", "", null, "");
        prefs.edit().putBoolean("enabled", false).putString("publishStatus", "Stopped")
            .putString("rpcStatus", lastStatus == null ? "Monitoring stopped" : lastStatus).apply();
        stopForeground(STOP_FOREGROUND_REMOVE);
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
