package com.vyperia.rpc;

import android.content.*;
import android.os.*;
import java.util.concurrent.*;

/** On-demand providers; no background scans for unselected apps. */
final class DetailEngine {
    private final Context ctx;
    private final SharedPreferences p;
    private final ExecutorService exec=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private final RobloxDetails roblox=new RobloxDetails();
    private String target="";
    private SmartDetail latest;
    private long next, expires;
    private int generation;
    private boolean busy, closed;
    DetailEngine(Context c,SharedPreferences p){ctx=c.getApplicationContext();this.p=p;}
    private String kind(String pkg){
        if("com.roblox.client".equals(pkg))return p.getBoolean("detailRoblox",false)?"roblox":"";
        if(SmartDetail.tiktok(pkg))return p.getBoolean("detailTikTok",false)?"tiktok":"";
        return p.getBoolean("detailMedia",false)?"media":"";
    }
    SmartDetail resolve(String pkg,boolean allowed,Runnable changed) {
        String kind=allowed&&!pkg.isEmpty()?kind(pkg):"";
        boolean gameRpc="roblox".equals(kind)&&p.getBoolean("detailRobloxRpc",false);
        boolean gameArtwork=gameRpc&&RpcPrefs.robloxArtwork(p,pkg);
        String wanted=kind.isEmpty()?"":pkg+":"+kind+":"+gameRpc+":"+gameArtwork;
        long now=SystemClock.elapsedRealtime();
        if(!target.equals(wanted)){
            target=wanted;latest=null;expires=next=0;++generation;status(wanted.isEmpty()?"Ordinary app presence":"Checking detailed activity...");
        }
        if(wanted.isEmpty()||closed)return null;
        if(!busy&&now>=next){
            next=now+("roblox".equals(kind)?(gameRpc?3000:9000):4000);
            if("tiktok".equals(kind)){
                TikTokDetails.request();
                accept(TikTokDetails.current(pkg),TikTokDetails.connected()?"TikTok feed details when available.":"Enable TikTok Accessibility service.",now);
            }else{
                busy=true;int gen=generation;
                exec.submit(()->{
                    RobloxDetails.Result result;
                    if("roblox".equals(kind))result=roblox.read(gameRpc,gameArtwork);
                    else{SmartDetail d=MediaDetails.read(ctx,pkg);result=new RobloxDetails.Result(d,MediaDetails.connected()?"Media session details when available.":"Enable media notification access.");}
                    main.post(()->{
                        busy=false;
                        if(closed||generation!=gen)return;
                        if(result.detail()==null&&result.status().contains("grant Vyperia RPC root"))next=SystemClock.elapsedRealtime()+60_000;
                        accept(result.detail(),result.status(),SystemClock.elapsedRealtime());
                        changed.run();
                    });
                });
            }
        }
        return now<expires?latest:null;
    }
    private void accept(SmartDetail found,String msg,long now){
        if(found!=null&&latest!=null&&found.key().equals(latest.key()))found=new SmartDetail(found.title(),found.creator(),found.image(),found.key(),found.type(),latest.startSeconds(),found.rich());
        latest=found;expires=now+25_000;status(msg);
    }
    private void status(String msg){if(!msg.equals(p.getString("detailStatus","")))p.edit().putString("detailStatus",msg).apply();}
    void close(){closed=true;generation++;latest=null;exec.shutdownNow();}
}
