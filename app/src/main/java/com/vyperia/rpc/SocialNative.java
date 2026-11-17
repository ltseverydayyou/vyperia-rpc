package com.vyperia.rpc;

import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;

final class SocialNative {
    private static final Handler h=new Handler(Looper.getMainLooper());
    private static boolean loaded, attempted, pumping;
    static boolean available(Context ctx){
        if(appId(ctx)==0)return false;
        if(!attempted){
            attempted=true;
            try{System.loadLibrary("discord_partner_sdk");System.loadLibrary("vyperia_social");loaded=true;}catch(LinkageError e){loaded=false;android.util.Log.e("VyperiaRPC","Social SDK load failed",e);}
        }
        return loaded;
    }
    static long appId(Context ctx){
        try{return Monitor.appId(ctx.getPackageManager().getApplicationInfo(ctx.getPackageName(),PackageManager.GET_META_DATA).metaData.getString("socialApplicationId","").replaceFirst("^discord-",""));}
        catch(Exception e){return 0;}
    }
    static boolean init(Activity activity){
        if(!available(activity))return false;
        try{
            Class<?> c=Class.forName("com.discord.socialsdk.DiscordSocialSdkInit");
            c.getMethod("setEngineActivity",Activity.class).invoke(null,activity);
            return true;
        }catch(Exception|LinkageError e){android.util.Log.e("VyperiaRPC","Social SDK initialization failed",e);return false;}
    }
    static void startPump(){
        if(pumping)return;pumping=true;h.post(loop);
    }
    private static final Runnable loop=new Runnable(){
        public void run(){
            if(!loaded){pumping=false;return;}
            pump();
            if(needsPump())h.postDelayed(this,200);
            else pumping=false;
        }
    };
    static native void pump();
    static native boolean needsPump();
    static native void authorize(long id);
    static native int authState();
    static native int connectionState();
    static native String status();
    static native void connect(long id);
    static native boolean publish(String name,String details,String state,long start,String image);
    static native int takeResult();
    static native void onlineStatus(int status);
    static native void disconnect();
    static native void forget();
}
