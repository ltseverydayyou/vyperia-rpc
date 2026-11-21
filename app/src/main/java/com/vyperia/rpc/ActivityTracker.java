package com.vyperia.rpc;

import java.util.*;
import java.util.function.Predicate;

final class ActivityTracker {
    static final int RESUMED=1, PAUSED=2, STOPPED=23, DESTROYED=24, SHUTDOWN=26, STARTUP=27;
    private static final class App {
        final Map<String,Long> visible=new HashMap<>();
        long resumed, stopped;
    }
    private final Map<String,App> apps=new HashMap<>();
    void reset(){apps.clear();}
    void event(String pkg,String cls,int type,long time){
        if(type==SHUTDOWN||type==STARTUP){reset();return;}
        if(pkg==null||pkg.isEmpty())return;
        if(type!=RESUMED&&type!=PAUSED&&type!=STOPPED&&type!=DESTROYED)return;
        String key=cls==null?"":cls;
        App a=apps.get(pkg);
        if(type==RESUMED){
            if(a==null){a=new App();apps.put(pkg,a);}
            a.visible.put(key,time);a.resumed=time;a.stopped=0;
        }else if(type==PAUSED){
            if(a==null){a=new App();apps.put(pkg,a);}
            if(!a.visible.containsKey(key))a.visible.put(key,time);
            if(a.resumed==0)a.resumed=time;
            a.stopped=0;
        }else if(a!=null){
            boolean visible = !a.visible.isEmpty();
            if (cls == null) a.visible.clear();
            else a.visible.remove(key);
            if (visible && a.visible.isEmpty()) a.stopped=time;
        }
    }
    String select(String current,long now,long grace,Predicate<String> eligible){
        App active=apps.get(current);
        if(active!=null&&eligible.test(current)&&!active.visible.isEmpty())return current;
        String best="";long latest=Long.MIN_VALUE;
        Iterator<Map.Entry<String,App>> it=apps.entrySet().iterator();
        while(it.hasNext()){
            Map.Entry<String,App> e=it.next();App a=e.getValue();
            if(a.visible.isEmpty()&&a.stopped>0&&now-a.stopped>Math.max(grace,300000L)){it.remove();continue;}
            if(!a.visible.isEmpty()&&eligible.test(e.getKey())&&a.resumed>latest){best=e.getKey();latest=a.resumed;}
        }
        if(!best.isEmpty())return best;
        if(active!=null&&eligible.test(current)&&active.stopped>0&&now>=active.stopped&&now-active.stopped<grace)return current;
        return "";
    }
}
