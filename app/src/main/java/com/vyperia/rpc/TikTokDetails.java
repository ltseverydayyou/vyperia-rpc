package com.vyperia.rpc;

import android.accessibilityservice.AccessibilityService;
import android.content.SharedPreferences;
import android.os.*;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.*;

/** Narrow allowlist: exact TikTok packages and known video-feed view IDs only. */
public final class TikTokDetails extends AccessibilityService {
    private static volatile TikTokDetails instance;
    private static volatile SmartDetail latest;
    private static volatile long at;
    private static volatile String lastPkg="";
    private Handler handler;
    private SharedPreferences prefs;
    private boolean pending;
    private final Runnable scan=()->{pending=false;refresh();};
    private void queueScan(){if(!pending&&handler!=null){pending=true;handler.postDelayed(scan,500);}}
    public static boolean connected(){return instance!=null;}
    static SmartDetail current(String pkg){return pkg.equals(lastPkg)&&SystemClock.elapsedRealtime()-at<30_000?latest:null;}
    static SmartDetail preview(){return SystemClock.elapsedRealtime()-at<60_000?latest:null;}
    static void request(){TikTokDetails s=instance;if(s!=null&&s.handler!=null)s.handler.post(s::queueScan);}
    @Override public void onServiceConnected(){handler=new Handler(Looper.getMainLooper());prefs=getSharedPreferences(Monitor.PREF,MODE_PRIVATE);instance=this;}
    @Override public void onAccessibilityEvent(AccessibilityEvent e){
        if(!enabled()||e==null||e.getPackageName()==null||!SmartDetail.tiktok(e.getPackageName().toString()))return;
        queueScan();
    }
    private boolean enabled(){return prefs!=null&&prefs.getBoolean("detailTikTok",false)&&(Monitor.running||prefs.getBoolean("detailLocalPreview",false));}
    private static void clear(){latest=null;lastPkg="";at=0;}
    @Override public void onInterrupt(){clear();}
    @Override public void onDestroy(){instance=null;if(handler!=null)handler.removeCallbacksAndMessages(null);clear();super.onDestroy();}
    private static String text(AccessibilityNodeInfo n){CharSequence t=n.getText();return t==null?"":t.toString();}
    private static String desc(AccessibilityNodeInfo n){CharSequence t=n.getContentDescription();return t==null?"":t.toString();}
    private static String id(AccessibilityNodeInfo n){String s=n.getViewIdResourceName();return s==null?"":s.substring(s.lastIndexOf('/')+1);}
    private static final Set<String> CAPTIONS=Set.of("desc","video_desc","video_description","caption","desc_text","aweme_desc","video_caption");
    private void refresh(){
        if(!enabled()){clear();return;}
        android.app.KeyguardManager k=getSystemService(android.app.KeyguardManager.class);
        PowerManager p=getSystemService(PowerManager.class);
        if((k!=null&&k.isKeyguardLocked())||(p!=null&&!p.isInteractive())){clear();return;}
        AccessibilityNodeInfo root=getRootInActiveWindow();if(root==null)return;
        String pkg=String.valueOf(root.getPackageName());
        if(!SmartDetail.tiktok(pkg)){root.recycle();if(Monitor.running)clear();return;}
        ArrayDeque<AccessibilityNodeInfo> q=new ArrayDeque<>();q.add(root);
        Set<String> names=new HashSet<>(),avatars=new HashSet<>(),captions=new LinkedHashSet<>(),sounds=new LinkedHashSet<>();
        boolean feed=false,editor=false;int count=0;
        while(!q.isEmpty()&&count++<400){
            AccessibilityNodeInfo n=q.removeFirst();
            try{
                if(!pkg.equals(String.valueOf(n.getPackageName()))||!n.isVisibleToUser())continue;
                String id=id(n);
                if(id.equals("video_visible_area_container")||id.equals("video_container_area"))feed=true;
                if(n.isEditable()||n.isPassword())editor=true;
                if(!n.isEditable()&&!n.isPassword()){
                    if(id.equals("title")&&String.valueOf(n.getClassName()).endsWith("Button"))names.add(text(n));
                    else if(id.equals("user_avatar"))avatars.add(desc(n));
                    else if(CAPTIONS.contains(id))captions.add(text(n));
                    else if(id.equals("r5m"))sounds.add(text(n));
                }
                for(int i=0;i<n.getChildCount()&&q.size()<400;i++){AccessibilityNodeInfo child=n.getChild(i);if(child!=null)q.add(child);}
            }finally{n.recycle();}
        }
        while(!q.isEmpty())q.removeFirst().recycle();
        names.remove("");avatars.remove("");captions.remove("");sounds.remove("");
        if(!feed||editor||names.size()!=1||avatars.size()!=1){clear();return;}
        SmartDetail found=SmartDetail.feed(feed,names.iterator().next(),avatars.iterator().next(),
            captions.size()==1?captions.iterator().next():"",sounds.size()==1?sounds.iterator().next():"",
            System.currentTimeMillis()/1000);
        if(found==null){clear();return;}
        SmartDetail old=latest;if(old!=null&&old.key().equals(found.key()))found=new SmartDetail(found.title(),found.creator(),found.image(),found.key(),found.type(),old.startSeconds());
        latest=found;lastPkg=pkg;at=SystemClock.elapsedRealtime();
    }
}
