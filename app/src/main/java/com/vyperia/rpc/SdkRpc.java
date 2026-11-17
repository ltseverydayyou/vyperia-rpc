package com.vyperia.rpc;

import android.content.Context;

final class SdkRpc implements RpcTransport {
    private final Context ctx;
    private final LocalRpc.Events events;
    private boolean wanted,wasReady,clearing;
    private int lastStatus=-1,lastOnline=-2;
    private String previous="";
    SdkRpc(Context ctx,LocalRpc.Events events){this.ctx=ctx;this.events=events;}
    public boolean active(){return wanted&&SocialNative.available(ctx)&&SocialNative.connectionState()==2;}
    public boolean connecting(){return wanted&&SocialNative.available(ctx)&&SocialNative.connectionState()!=3;}
    public void connect(long id){
        if(!SocialNative.available(ctx)||id!=SocialNative.appId(ctx)||SocialNative.authState()!=2){
            events.status("Standalone mode: link Discord first");return;
        }
        wanted=true;wasReady=false;lastOnline=-2;lastStatus=-1;
        SocialNative.connect(id);SocialNative.startPump();
    }
    public void poll(){
        if(!wanted||!SocialNative.available(ctx))return;
        int s=SocialNative.connectionState();
        String msg=SocialNative.status();
        if(s!=lastStatus||!msg.equals(previous)){lastStatus=s;previous=msg;events.status(msg);}
        if(s==2&&!wasReady){wasReady=true;lastOnline=-2;events.ready();}
        if(s!=2)wasReady=false;
        if(s==2&&!clearing){
            int desired=ctx.getSharedPreferences(Monitor.PREF,Context.MODE_PRIVATE).getInt("socialStatus",-1);
            if(desired!=lastOnline){lastOnline=desired;if(desired>=0&&desired<=3)SocialNative.onlineStatus(desired);}
        }
        int r=SocialNative.takeResult();if(r!=0)events.result(false,r>0);
    }
    public boolean set(String name,String details,String state,long start,String image){
        if(!active())return false;
        boolean ok=SocialNative.publish(name,details,state,start,image);
        if(ok&&name==null)events.status("Standalone clear submitted; server acknowledgement unavailable");
        return ok;
    }
    public void prepareStop(){clearing=true;}
    public void close(){
        if(wanted&&SocialNative.available(ctx)){SocialNative.disconnect();SocialNative.startPump();}
        wanted=false;wasReady=false;lastStatus=-1;
    }
}
