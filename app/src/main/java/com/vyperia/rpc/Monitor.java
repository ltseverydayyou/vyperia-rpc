package com.vyperia.rpc;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;

public final class Monitor extends Service {
    static final String PREF="rpc", STOP="com.vyperia.rpc.STOP";
    static volatile boolean running;
    private final Handler h=new Handler(Looper.getMainLooper());
    private LocalRpc rpc;
    private IconResolver icons;
    private SharedPreferences prefs;
    private UsageStatsManager usage;
    private String top="",current="",sent=null;
    private long scan,start,retry;
    private String configured="";
    private boolean initial=true;
    static boolean allowed(Context c){
        AppOpsManager a=(AppOpsManager)c.getSystemService(APP_OPS_SERVICE);
        return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static long appId(String s){try{long n=Long.parseUnsignedLong(s.trim());return n>0?n:0;}catch(Exception e){return 0;}}
    @Override public void onCreate(){
        super.onCreate();prefs=getSharedPreferences(PREF,MODE_PRIVATE);usage=getSystemService(UsageStatsManager.class);
        icons=new IconResolver(getSharedPreferences("icon_cache",MODE_PRIVATE));
        rpc=new LocalRpc(this,h,new LocalRpc.Events(){
            public void status(String s){prefs.edit().putString("rpcStatus",s).apply();}
            public void ready(){sent=null;publish();}
        });
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("monitor","Rich Presence monitoring",NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i!=null&&STOP.equals(i.getAction())){prefs.edit().putBoolean("enabled",false).apply();stopSelf();return START_NOT_STICKY;}
        if(i==null&&(!prefs.getBoolean("enabled",false)||!prefs.getBoolean("restart",false))){stopSelf();return START_NOT_STICKY;}
        if(!running){running=true;prefs.edit().putBoolean("enabled",true).apply();startForeground(7,notification("Waiting for game"));h.post(tick);}
        return prefs.getBoolean("restart",false)?START_STICKY:START_NOT_STICKY;
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,Monitor.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"monitor").setSmallIcon(R.drawable.ic_rpc).setContentTitle("Vyperia RPC").setContentText(s).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).build();
    }
    private final Runnable tick=new Runnable(){public void run(){try{update();}catch(Exception e){prefs.edit().putString("rpcStatus","Monitor: "+e.getMessage()).apply();}if(running)h.postDelayed(this,2000);}};
    private void update(){
        if(!allowed(this)){prefs.edit().putBoolean("enabled",false).putString("rpcStatus","Usage access required").apply();stopSelf();return;}
        long now=System.currentTimeMillis();
        String config=prefs.getString("appId","");
        if(!config.equals(configured)){configured=config;rpc.close();sent=null;retry=0;}
        long appId=appId(config);
        if(appId!=0&&!rpc.connecting()&&now>=retry){retry=now+15000;rpc.connect(appId);}
        if(appId==0)prefs.edit().putString("rpcStatus","Enter your Discord application ID").apply();
        long from=initial?now-3600000:Math.min(scan,now);
        UsageEvents events=usage.queryEvents(from,now);
        if(events!=null){
            UsageEvents.Event event=new UsageEvents.Event();
            while(events.hasNextEvent()){
                events.getNextEvent(event);
                if(event.getEventType()==UsageEvents.Event.ACTIVITY_RESUMED||event.getEventType()==UsageEvents.Event.MOVE_TO_FOREGROUND)top=event.getPackageName();
                else if(event.getEventType()==UsageEvents.Event.ACTIVITY_PAUSED&&event.getPackageName().equals(top))top="";
            }
        }
        initial=false;scan=now;
        PowerManager pm=getSystemService(PowerManager.class);
        KeyguardManager km=getSystemService(KeyguardManager.class);
        String next=(pm.isInteractive()&&!km.isKeyguardLocked()&&eligible(top))?top:"";
        if(!next.equals(current)){
            current=next;start=now/1000;
            String title=label(next);
            prefs.edit().putString("detected",title).putString("detectedPkg",next).putLong("start",start).apply();
            getSystemService(NotificationManager.class).notify(7,notification(next.isEmpty()?"Waiting for game":title));
        }
        publish();
    }
    private boolean eligible(String pkg){
        if(pkg==null||pkg.isEmpty()||pkg.equals(getPackageName())||pkg.equals("com.discord")||pkg.equals("com.android.systemui"))return false;
        Set<String> allow=prefs.getStringSet("allow",Collections.emptySet()), deny=prefs.getStringSet("deny",Collections.emptySet());
        if(deny.contains(pkg))return false;if(allow.contains(pkg))return true;
        if(!prefs.getBoolean("auto",true))return false;
        try{ApplicationInfo ai=getPackageManager().getApplicationInfo(pkg,0);return ai.category==ApplicationInfo.CATEGORY_GAME||(ai.flags&ApplicationInfo.FLAG_IS_GAME)!=0||pkg.equals("com.roblox.client");}catch(Exception e){return false;}
    }
    private String label(String pkg){if(pkg.isEmpty())return "";try{return getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg,0)).toString();}catch(Exception e){return pkg;}}
    private String limit(String s){
        s=s.trim();if(s.length()>128)s=s.substring(0,128);
        return s.length()<2?"On Android":s;
    }
    private void publish(){
        String name=label(current);
        boolean custom=prefs.getBoolean("customDetails",false);
        String details=limit(custom?prefs.getString("details","Mobile gaming"):"Playing "+name);
        String state=limit(custom?prefs.getString("state","Playing on Android"):"On Android");
        String mode=prefs.getString("iconMode","default");
        String image="";
        if(!current.isEmpty()){
            if("auto".equals(mode))image=icons.get(current,()->h.post(()->{if(running)publish();}));
            else if("custom".equals(mode))image=prefs.getString("image","").trim();
        }
        if(image.length()>300)image="";
        String key=current.isEmpty()?"":current+"|"+details+"|"+state+"|"+image+"|"+start;
        prefs.edit().putString("liveDetails",current.isEmpty()?"":details).putString("liveState",current.isEmpty()?"":state)
            .putString("iconStatus",current.isEmpty()?"":("auto".equals(mode)?(image.isEmpty()?"Store icon unavailable or loading":"Store icon resolved"):("custom".equals(mode)?"Custom image":"Discord application icon"))).apply();
        if(!rpc.active()||key.equals(sent))return;
        if(rpc.set(current.isEmpty()?null:name,details,state,start,image))sent=key;
    }
    @Override public void onDestroy(){
        running=false;h.removeCallbacksAndMessages(null);
        if(rpc!=null){if(rpc.active())rpc.set(null,null,null,0,null);rpc.close();}
        if(icons!=null)icons.close();
        prefs.edit().putString("detected","").putString("detectedPkg","").putString("liveDetails","").putString("liveState","").putString("iconStatus","").putString("rpcStatus","Stopped").apply();
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
