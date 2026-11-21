package com.vyperia.rpc;

import java.util.function.Predicate;

public final class ActivityTrackerTest {
    static final Predicate<String> eligible=p->p.equals("game")||p.equals("other");
    static void eq(String name,String actual,String expected){
        if(!actual.equals(expected))throw new AssertionError(name+": expected "+expected+", got "+actual);
        System.out.println("PASS "+name);
    }
    public static void main(String[] args){
        ActivityTracker t=new ActivityTracker();
        t.event("game","Main",1,1000);
        eq("start game",t.select("",1000,30000,eligible),"game");
        t.event("game","Main",2,2000);
        t.event("float","Window",1,2001);
        eq("floating window focus",t.select("game",2001,0,eligible),"game");
        t.event("other","Window",1,3000);
        eq("selected floating app keeps active game",t.select("game",3000,0,eligible),"game");
        t.event("other","Window",23,4000);
        eq("floating app closed",t.select("game",4000,0,eligible),"game");
        t.event("game","Settings",1,5000);
        t.event("game","Main",23,5001);
        eq("same app activity transition",t.select("game",5001,0,eligible),"game");
        t.event("game","Settings",23,6000);
        eq("short background switch",t.select("game",16000,30000,eligible),"game");
        eq("grace expires",t.select("game",36000,30000,eligible),"");
        eq("grace off",t.select("game",6001,0,eligible),"");
        t.event("other","Main",1,7000);
        eq("another tracked game replaces stopped game",t.select("game",7000,30000,eligible),"other");
        eq("excluded app never published",t.select("other",7000,30000,p->false),"");
        t.event(null,null,27,8000);
        eq("startup clears old lifecycle",t.select("other",8000,30000,eligible),"");
        t.event("game","Main",2,9000);
        eq("paused activity found during startup scan",t.select("",9000,0,eligible),"game");
        t.event("game","Main",24,9500);
        eq("destroyed activity can clear",t.select("game",9500,0,eligible),"");
        t.event("game","Main",1,10000);
        t.event("game",null,23,11000);
        t.event("game","Main",23,35000);
        eq("duplicate stops do not extend grace",t.select("game",41000,30000,eligible),"");
    }
}
