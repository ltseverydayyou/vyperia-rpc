package com.vyperia.rpc;

import android.content.SharedPreferences;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;

final class IconResolver {
    private static final Pattern OG=Pattern.compile("<meta\\s+property=\"og:image\"\\s+content=\"([^\"]+)\"",Pattern.CASE_INSENSITIVE);
    private static final long TTL=7L*24*60*60*1000, MISS=60L*60*1000;
    private final SharedPreferences cache;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Set<String> pending=new HashSet<>();
    private volatile boolean closed;
    IconResolver(SharedPreferences cache){this.cache=cache;}
    String get(String pkg,Runnable changed){
        if(pkg.isEmpty()||closed)return "";
        String url=cache.getString(pkg,"");
        long age=System.currentTimeMillis()-cache.getLong(pkg+".time",0);
        if(age>=0&&age<(url.isEmpty()?MISS:TTL))return url;
        synchronized(pending){if(!pending.add(pkg))return url;}
        worker.execute(()->{
            String found="";
            try{found=resolve(pkg);}catch(Exception ignored){}
            if(!closed){cache.edit().putString(pkg,found).putLong(pkg+".time",System.currentTimeMillis()).apply();}
            synchronized(pending){pending.remove(pkg);}
            if(!closed)changed.run();
        });
        return url;
    }
    private String resolve(String pkg) throws Exception {
        if(!pkg.matches("[A-Za-z0-9_.]+"))return "";
        URL url=new URL("https://play.google.com/store/apps/details?id="+Uri.encode(pkg)+"&hl=en");
        HttpURLConnection c=(HttpURLConnection)url.openConnection();
        c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("User-Agent","Mozilla/5.0 (Android) VyperiaRPC/1.0");
        c.setRequestProperty("Accept","text/html");
        try{
            if(c.getResponseCode()!=200)return "";
            try(InputStream in=c.getInputStream()){
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                byte[] buf=new byte[8192];int n,total=0;
                while((n=in.read(buf))!=-1&&total<1048576){
                    out.write(buf,0,n);total+=n;
                    Matcher m=OG.matcher(new String(out.toByteArray(),StandardCharsets.UTF_8));
                    if(m.find()){
                        String image=m.group(1).replace("&amp;","&");
                        Uri parsed=Uri.parse(image);
                        if("https".equals(parsed.getScheme())&&"play-lh.googleusercontent.com".equals(parsed.getHost())&&image.length()<=300)return image;
                        return "";
                    }
                }
            }
        }finally{c.disconnect();}
        return "";
    }
    void close(){closed=true;worker.shutdownNow();}
}
