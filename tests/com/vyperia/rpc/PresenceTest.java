package com.vyperia.rpc;

public final class PresenceTest {
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
        System.out.println("PASS " + label);
    }

    public static void main(String[] args) {
        Presence.Fields fields = new Presence.Fields("My App", "Phone $1 {android}", "NX819J", "17", "37", "68%");
        Presence activity = Presence.format(fields, "Playing {app}", "{phone} · Android {android} · {battery}", 400, "app_icon", 0);
        check(activity.details().isEmpty(), "redundant default app name omitted");
        check(Presence.format(fields,"{app}","Battery: {battery}",400,"",0).details().isEmpty(),"duplicate app name omitted");
        check(Presence.format(fields,"Working in {app}","Battery: {battery}",400,"",0).details().equals("Working in My App"),"meaningful custom detail retained");
        check(new Presence("Roblox","Armor Mayhem","By infinite cat gen",11,"",0).details().equals("Armor Mayhem"),"game title retained");
        check(activity.state().equals("Phone $1 {android} · Android 17 · 68%"), "device fields and literal substitutions");
        check(Presence.render("", fields).isEmpty(), "blank line is omitted");
        check(Presence.limit("🎮".repeat(150), 128).equals("🎮".repeat(128)), "Unicode length preserves characters");

        PublishQueue queue = new PublishQueue();
        check(queue.ready(activity, 0), "initial publish");
        queue.submit(activity, 0);
        check(!queue.synced(activity) && !queue.ready(null, 10), "one request in flight without acknowledgement");
        queue.finish(false, 20);
        check(!queue.ready(activity, 2000) && queue.ready(activity, 2020), "failed publication retries");
        queue.submit(activity, 2020);
        queue.finish(true, 2030);
        check(queue.synced(activity) && !queue.ready(activity, 5000), "acknowledged activity is deduplicated");
        queue.urgent();
        check(queue.ready(null, 2031), "urgent clear");
        queue.submit(null, 2031);
        check(queue.expired(12031), "lost acknowledgement expires");
        queue.reset();
        check(queue.ready(activity, 13000), "reconnect resends the desired activity");
    }
}
