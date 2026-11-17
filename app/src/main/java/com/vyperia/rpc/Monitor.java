package com.vyperia.rpc;

import android.app.*;
import android.app.usage.*;
import android.content.*;
import android.content.pm.*;
import android.os.*;
import java.util.*;

public final class Monitor extends Service {
    static final String PREF="rpc", STOP="com.vyperia.rpc.STOP", CLEAR="com.vyperia.rpc.CLEAR", RESTART="com.vyperia.rpc.RESTART";
    static volatile boolean running;
    private final Handler h=new Handler(Looper.getMainLooper());
    private RpcTransport rpc;
    private LocalRpc.Events rpcEvents;
    private String transportMode="local";
    private IconResolver icons;
    private SharedPreferences prefs;
    private UsageStatsManager usage;
    private final ActivityTracker tracker=new ActivityTracker();
    private String current="",sent=null;
    private long scan,start,retry;
    private String configured="";
    private boolean initial=true,clearing=false,resumeAfterClear=false;
    private int clearEpoch;
    private String finalStatus;
    static boolean allowed(Context c){
        AppOpsManager a=(AppOpsManager)c.getSystemService(APP_OPS_SERVICE);
        return a.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS,android.os.Process.myUid(),c.getPackageName())==AppOpsManager.MODE_ALLOWED;
    }
    static long appId(String s){try{long n=Long.parseUnsignedLong(s.trim());return n>0?n:0;}catch(Exception e){return 0;}}
    @Override public void onCreate(){
        super.onCreate();prefs=getSharedPreferences(PREF,MODE_PRIVATE);usage=getSystemService(UsageStatsManager.class);
        icons=new IconResolver(this,getSharedPreferences("icon_cache",MODE_PRIVATE));
        rpcEvents=new LocalRpc.Events(){
            public void status(String s){prefs.edit().putString("rpcStatus",s).apply();}
            public void ready(){sent=null;if(clearing)sendClear();else publish();}
            public void result(boolean clear,boolean ok){if(clearing&&clear){int gen=clearEpoch;h.postDelayed(()->{if(clearing&&gen==clearEpoch)finishClear(ok);},ok?750:0);}}
        };
        transportMode=mode();rpc=createTransport(transportMode);
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel("monitor","Rich Presence monitoring",NotificationManager.IMPORTANCE_LOW));
    }
    private String mode(){return "standalone".equals(prefs.getString("connectionMode","local"))&&SocialNative.available(this)?"standalone":"local";}
    private RpcTransport createTransport(String mode){return "standalone".equals(mode)?new SdkRpc(this,rpcEvents):new LocalRpc(this,h,rpcEvents);}
    private String configId(){return "standalone".equals(transportMode)?Long.toString(SocialNative.appId(this)):prefs.getString("appId","");}
    @Override public int onStartCommand(Intent i,int flags,int id){
        String action=i==null?null:i.getAction();
        if(STOP.equals(action)||CLEAR.equals(action)||RESTART.equals(action)){
            if(!running){running=true;startForeground(7,notification("Clearing Discord activity"));}
            beginClear(RESTART.equals(action));return START_NOT_STICKY;
        }
        if(clearing)return START_NOT_STICKY;
        if(!prefs.getBoolean("rpcConsentV1",false)){prefs.edit().putBoolean("enabled",false).putString("rpcStatus","Open Vyperia RPC and review consent").apply();stopSelf();return START_NOT_STICKY;}
        if(i==null&&(!prefs.getBoolean("enabled",false)||!prefs.getBoolean("restart",false))){stopSelf();return START_NOT_STICKY;}
        if(!running){running=true;finalStatus=null;prefs.edit().putBoolean("enabled",true).apply();startForeground(7,notification("Waiting for game"));h.post(tick);}
        return prefs.getBoolean("restart",false)?START_STICKY:START_NOT_STICKY;
    }
    private void beginClear(boolean resume){
        clearing=true;resumeAfterClear=resume;finalStatus=null;int gen=++clearEpoch;
        h.removeCallbacks(tick);
        prefs.edit().putBoolean("enabled",false).putString("rpcStatus","Clearing Discord activity...").apply();
        getSystemService(NotificationManager.class).notify(7,notification("Clearing Discord activity"));
        long id=appId(configured.isEmpty()?configId():configured);
        if(id==0){finishClear(false);return;}
        rpc.prepareStop();
        if(rpc.active())sendClear();else{rpc.close();rpc.prepareStop();rpc.connect(id);}
        h.postDelayed(()->{if(clearing&&gen==clearEpoch)finishClear(false);},15000);
        h.post(clearPoll);
    }
    private final Runnable clearPoll=new Runnable(){public void run(){if(clearing){rpc.poll();if(clearing)h.postDelayed(this,250);}}};
    private void sendClear(){
        if(!rpc.set(null,null,null,0,null))finishClear(false);
        else if(rpc instanceof SdkRpc){int gen=clearEpoch;h.postDelayed(()->{if(clearing&&gen==clearEpoch)finishClear(false);},1500);}
    }
    private void finishClear(boolean ok){
        if(!clearing)return;
        clearing=false;++clearEpoch;h.removeCallbacks(clearPoll);
        rpc.close();sent=null;retry=0;
        finalStatus=ok?"Discord acknowledged activity clear":rpc instanceof SdkRpc?"Standalone disconnected; clear not acknowledged":"Clear not confirmed. Check Discord activity settings or restart Discord.";
        prefs.edit().putString("rpcStatus",finalStatus).putString("detected","").putString("detectedPkg","").putString("liveDetails","").putString("liveState","").putString("iconStatus","").apply();
        if(resumeAfterClear){
            resumeAfterClear=false;finalStatus=null;current="";tracker.reset();initial=true;configured="";transportMode=mode();rpc=createTransport(transportMode);
            prefs.edit().putBoolean("enabled",true).apply();h.post(tick);
        }else stopSelf();
    }
    private Notification notification(String s){
        PendingIntent open=PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,2,new Intent(this,Monitor.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"monitor").setSmallIcon(R.drawable.ic_rpc).setContentTitle("Vyperia RPC").setContentText(s).setContentIntent(open).addAction(new Notification.Action.Builder(null,"Stop",stop).build()).setOngoing(true).build();
    }
    private final Runnable tick=new Runnable(){public void run(){try{update();}catch(Exception e){prefs.edit().putString("rpcStatus","Monitor: "+e.getMessage()).apply();}if(running&&!clearing)h.postDelayed(this,2000);}};
    private void update(){
        if(!prefs.getBoolean("rpcConsentV1",false)){beginClear(false);return;}
        if(!allowed(this)){prefs.edit().putBoolean("enabled",false).putString("rpcStatus","Usage access required").apply();beginClear(false);return;}
        long now=System.currentTimeMillis();
        String wantedMode=mode();
        if(!transportMode.equals(wantedMode)){if(rpc.active()){beginClear(true);return;}rpc.close();transportMode=wantedMode;rpc=createTransport(transportMode);configured="";retry=0;sent=null;}
        String config=configId();
        if(!config.equals(configured)){if(!configured.isEmpty()&&rpc.active()){beginClear(true);return;}configured=config;rpc.close();sent=null;retry=0;}
        long appId=appId(config);
        if(appId!=0&&!rpc.connecting()&&now>=retry){retry=now+15000;rpc.connect(appId);}
        rpc.poll();
        if(appId==0)prefs.edit().putString("rpcStatus","Enter your Discord application ID").apply();
        if(!initial&&now<scan){tracker.reset();initial=true;}
        long from=initial?now-86400000L:scan;
        UsageEvents events=usage.queryEvents(from,now);
        if(events!=null){
            UsageEvents.Event event=new UsageEvents.Event();
            while(events.hasNextEvent()){
                events.getNextEvent(event);
                tracker.event(event.getPackageName(),event.getClassName(),event.getEventType(),event.getTimeStamp());
            }
            initial=false;scan=now;
        }
        PowerManager pm=getSystemService(PowerManager.class);
        KeyguardManager km=getSystemService(KeyguardManager.class);
        long grace=Math.max(0,Math.min(300,prefs.getInt("backgroundGrace",30)))*1000L;
        String next=(pm.isInteractive()&&!km.isKeyguardLocked())?tracker.select(current,now,grace,this::eligible):"";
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
        if(clearing)return;
        String name=label(current);
        boolean custom=prefs.getBoolean("customDetails",false);
        String details=limit(custom?prefs.getString("details","Mobile gaming"):"Playing "+name);
        String state=limit(custom?prefs.getString("state","Playing on Android"):"On Android");
        String mode=prefs.getString("iconMode","default");
        String image="";
        if(!current.isEmpty()){
            if("auto".equals(mode)&&prefs.getBoolean("iconUploadConsent",false))image=icons.get(current,()->h.post(()->{if(running&&!clearing)publish();}));
            else if("custom".equals(mode))image=prefs.getString("image","").trim();
        }
        if(image.length()>300)image="";
        String key=current.isEmpty()?"":current+"|"+details+"|"+state+"|"+image+"|"+start;
        prefs.edit().putString("liveDetails",current.isEmpty()?"":details).putString("liveState",current.isEmpty()?"":state)
            .putString("iconStatus",current.isEmpty()?"":("auto".equals(mode)?(image.isEmpty()?"Installed icon pending, unavailable or upload not enabled":"Installed icon URL ready"):("custom".equals(mode)?"Custom image":"Discord application icon"))).apply();
        if(!rpc.active()||key.equals(sent))return;
        if(rpc.set(current.isEmpty()?null:name,details,state,start,image))sent=key;
    }
    @Override public void onDestroy(){
        running=false;h.removeCallbacksAndMessages(null);
        if(rpc!=null){if(finalStatus==null&&rpc.active())rpc.set(null,null,null,0,null);rpc.close();}
        if(icons!=null)icons.close();
        prefs.edit().putString("detected","").putString("detectedPkg","").putString("liveDetails","").putString("liveState","").putString("iconStatus","").putString("rpcStatus",finalStatus==null?"Stopped (clear not confirmed)":finalStatus).apply();
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    @Override public IBinder onBind(Intent i){return null;}
}
