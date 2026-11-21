package com.vyperia.rpc;

import java.util.Objects;

final class PublishQueue {
    private Presence confirmed, pending;
    private boolean known, waiting;
    private long deadline, retryAt;
    private int failures;

    void reset() {
        confirmed = pending = null;
        known = waiting = false;
        deadline = retryAt = 0;
        failures = 0;
    }

    boolean synced(Presence want) { return known && Objects.equals(want, confirmed); }

    boolean ready(Presence want, long now) {
        return !waiting && now >= retryAt && !synced(want);
    }

    void submit(Presence want, long now) {
        pending = want;
        waiting = true;
        deadline = now + 10_000L;
    }

    void urgent() { retryAt = 0; }

    boolean expired(long now) { return waiting && now >= deadline; }

    boolean waiting() { return waiting; }

    Presence pending() { return pending; }

    void finish(boolean ok, long now) {
        if (!waiting) return;
        waiting = false;
        if (ok) {
            confirmed = pending;
            known = true;
            failures = 0;
            retryAt = now + 1200L;
        } else retryAt = now + Math.min(60_000L, 2000L << Math.min(failures++, 5));
        pending = null;
    }
}
