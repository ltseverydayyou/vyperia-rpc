package com.vyperia.rpc;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Process-local metadata, never a browsing-history store. */
record SmartDetail(String title, String creator, String image, String key, int type, long startSeconds, Rich rich) {
    record Rich(String details,String state,Long start,Long end,String large,String largeText,String small,String smallText) {}
    SmartDetail(String title,String creator,String image,String key,int type,long startSeconds){this(title,creator,image,key,type,startSeconds,null);}
    static final int PLAYING=0, LISTENING=2, WATCHING=3;
    SmartDetail {
        title=Presence.limit(title,128); creator=Presence.limit(creator,120);
        image=publicArtwork(image); key=Presence.limit(key,256);
    }
    Presence decorate(Presence base, boolean artwork, boolean timer) {
        String desc=title.isEmpty()?base.details():title;
        String state=creator.isEmpty()?base.state():"By "+creator;
        long start=timer?(startSeconds>0?startSeconds:base.start()):0;
        String large=artwork&&!image.isEmpty()?image:base.image();
        if(rich==null)return new Presence(base.name(),desc,state,start,large,type);
        if(rich.details()!=null)desc=rich.details();
        if(rich.state()!=null)state=rich.state();
        if(timer&&rich.start()!=null)start=rich.start();
        long end=timer&&rich.end()!=null?rich.end():0;
        if(end>0&&start>end)start=0;
        return new Presence(base.name(),desc,state,start,artwork&&rich.large()!=null?rich.large():large,type,end,artwork&&rich.largeText()!=null?rich.largeText():base.name(),artwork&&rich.small()!=null?rich.small():"",artwork&&rich.smallText()!=null?rich.smallText():"");
    }
    static String publicArtwork(String input) {
        if(input==null||input.length()>512)return "";
        try {
            URI u=new URI(input);
            String h=u.getHost();
            if(!"https".equalsIgnoreCase(u.getScheme())||h==null||u.getUserInfo()!=null||
                u.getQuery()!=null||u.getFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return "";
            h=h.toLowerCase(Locale.ROOT);
            boolean trusted=h.equals("rbxcdn.com")||h.endsWith(".rbxcdn.com")||
                h.equals("i.scdn.co")||h.endsWith(".spotifycdn.com")||
                h.equals("i.ytimg.com")||h.equals("yt3.ggpht.com");
            return trusted?input:"";
        }catch(Exception e){return "";}
    }
    static boolean tiktok(String pkg){
        return "com.zhiliaoapp.musically".equals(pkg)||"com.ss.android.ugc.trill".equals(pkg);
    }
    record Join(long timestamp,String place,String universe) {}
    static final Pattern ID=Pattern.compile("[0-9]{5,20}");
    /** Only consume pre-filtered, numeric join and leave events, never raw logs. */
    static Join latestJoin(String records) {
        Join latest=null;
        double last=-1, leave=-1;
        for(String line:records.split("\\R")){
            String[] a=line.trim().split("\\s+");
            try {
                double ts=Double.parseDouble(a[1]);
                if(!Double.isFinite(ts)||ts<0)continue;
                if(a.length==4&&a[0].equals("J")&&ID.matcher(a[2]).matches()&&ID.matcher(a[3]).matches()){
                    if(ts>=last){latest=new Join((long)ts,a[2],a[3]);last=ts;}
                }else if(a.length==2&&a[0].equals("L"))leave=Math.max(ts,leave);
            }catch(RuntimeException ignored){}
        }
        return latest!=null&&last>leave?latest:null;
    }
    static SmartDetail feed(boolean video, String author, String avatar, String caption,String sound,long since) {
        if(!video||author==null||avatar==null)return null;
        String name=Presence.limit(author,100);
        if(name.isEmpty()||!avatar.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT)))return null;
        String text=Presence.limit(caption,128),audio=Presence.limit(sound,110);
        String title=!text.isEmpty()?text:!audio.isEmpty()?"Sound: "+audio:"Watching TikTok";
        return new SmartDetail(title,name,"","tiktok:"+name+":"+title,WATCHING,since);
    }
}
