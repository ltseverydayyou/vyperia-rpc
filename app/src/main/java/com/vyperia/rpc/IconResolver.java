package com.vyperia.rpc;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.*;

final class IconResolver {
    private static final long TTL=68L*60*60*1000, MISS=10L*60*1000;
    private final Context ctx;
    private final SharedPreferences cache;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Set<String> pending=new HashSet<>();
    private volatile boolean closed;
    IconResolver(Context ctx,SharedPreferences cache){this.ctx=ctx;this.cache=cache;}
    String get(String pkg,Runnable changed){
        if(pkg.isEmpty()||closed)return "";
        long version;
        try{version=ctx.getPackageManager().getPackageInfo(pkg,0).lastUpdateTime;}catch(Exception e){return "";}
        String key="installed:"+pkg+":"+version;
        String url=cache.getString(key,"");
        long age=System.currentTimeMillis()-cache.getLong(key+".time",0);
        if(age>=0&&age<(url.isEmpty()?MISS:TTL))return url;
        synchronized(pending){if(!pending.add(key))return url;}
        worker.execute(()->{
            String found="";
            try{
                byte[] png=render(pkg);
                if(!closed&&ctx.getSharedPreferences(Monitor.PREF,Context.MODE_PRIVATE).getBoolean("iconUploadConsent",false)
                    &&"auto".equals(ctx.getSharedPreferences(Monitor.PREF,Context.MODE_PRIVATE).getString("iconMode","default")))found=upload(png);
            }catch(Exception ignored){}
            if(!closed)cache.edit().putString(key,found).putLong(key+".time",System.currentTimeMillis()).apply();
            synchronized(pending){pending.remove(key);}
            if(!closed)changed.run();
        });
        return "";
    }
    private byte[] render(String pkg)throws Exception{
        Drawable d=ctx.getPackageManager().getApplicationIcon(pkg);
        Bitmap bmp=Bitmap.createBitmap(256,256,Bitmap.Config.ARGB_8888);
        try{
            d.setBounds(0,0,256,256);d.draw(new Canvas(bmp));
            ByteArrayOutputStream out=new ByteArrayOutputStream();
            if(!bmp.compress(Bitmap.CompressFormat.PNG,100,out))throw new IOException("PNG encoding failed");
            return out.toByteArray();
        }finally{bmp.recycle();}
    }
    private String upload(byte[] png)throws Exception{
        String boundary="Vyperia"+UUID.randomUUID().toString().replace("-","");
        HttpURLConnection c=(HttpURLConnection)new URL("https://litterbox.catbox.moe/resources/internals/api.php").openConnection();
        c.setConnectTimeout(10000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);
        c.setRequestMethod("POST");c.setDoOutput(true);
        c.setRequestProperty("Content-Type","multipart/form-data; boundary="+boundary);
        c.setRequestProperty("User-Agent","VyperiaRPC/1.0");
        try{
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            String pre="--"+boundary+"\r\nContent-Disposition: form-data; name=\"reqtype\"\r\n\r\nfileupload\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"time\"\r\n\r\n72h\r\n--"+boundary+"\r\nContent-Disposition: form-data; name=\"fileToUpload\"; filename=\"icon.png\"\r\nContent-Type: image/png\r\n\r\n";
            body.write(pre.getBytes(StandardCharsets.UTF_8));body.write(png);body.write(("\r\n--"+boundary+"--\r\n").getBytes(StandardCharsets.UTF_8));
            c.setFixedLengthStreamingMode(body.size());
            try(OutputStream out=c.getOutputStream()){body.writeTo(out);}
            if(c.getResponseCode()!=200)return "";
            try(InputStream in=c.getInputStream()){
                byte[] buf=new byte[512];int n;ByteArrayOutputStream response=new ByteArrayOutputStream();
                while((n=in.read(buf))!=-1&&response.size()<1024)response.write(buf,0,n);
                String url=new String(response.toByteArray(),StandardCharsets.UTF_8).trim();Uri u=Uri.parse(url);
                if("https".equals(u.getScheme())&&"litter.catbox.moe".equals(u.getHost())&&url.length()<=300)return url;
            }
        }finally{c.disconnect();}
        return "";
    }
    void close(){closed=true;worker.shutdownNow();}
}
