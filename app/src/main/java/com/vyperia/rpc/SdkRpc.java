package com.vyperia.rpc;

import android.content.Context;

final class SdkRpc implements RpcTransport {
    private final Context ctx;
    private final Events events;
    private boolean wanted, ready, clearing;
    private int lastOnline = -2;
    private String lastStatus = "";

    SdkRpc(Context ctx, Events events) {
        this.ctx = ctx;
        this.events = events;
    }

    @Override public boolean active() { return wanted && SocialNative.connectionState() == 2; }

    @Override public boolean connecting() { return wanted && SocialNative.connectionState() == 1; }

    @Override public void connect(long id) {
        if (!SocialNative.available(ctx) || id != SocialNative.appId(ctx) || SocialNative.authState() != 2) {
            events.status("Link Discord in Connection");
            return;
        }
        wanted = true;
        ready = false;
        lastOnline = -2;
        lastStatus = "";
        SocialNative.connect(id);
        SocialNative.startPump();
    }

    @Override public void poll() {
        if (!wanted) return;
        String status = SocialNative.accountStatus();
        if (!status.equals(lastStatus)) {
            lastStatus = status;
            events.status(status);
        }
        boolean current = active();
        if (current && !ready) {
            ready = true;
            lastOnline = -2;
            events.ready();
        } else if (!current) ready = false;

        if (current && !clearing) {
            int desired = ctx.getSharedPreferences(Monitor.PREF, Context.MODE_PRIVATE).getInt("socialStatus", -1);
            if (desired != lastOnline) {
                lastOnline = desired;
                if (desired >= 0 && desired <= 3) SocialNative.onlineStatus(desired);
            }
        }
        int result = SocialNative.takeResult();
        if (result != 0) events.result(result > 0 ? Receipt.ACK : Receipt.ERROR);
    }

    @Override public boolean set(Presence data) {
        if (!active() || !SocialNative.publish(data)) return false;
        if (data == null) events.result(Receipt.SUBMITTED);
        return true;
    }

    @Override public void prepareStop() { clearing = true; }

    @Override public void close() {
        if (wanted) {
            SocialNative.disconnect();
            SocialNative.startPump();
        }
        wanted = ready = clearing = false;
        lastStatus = "";
    }
}
