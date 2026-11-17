package com.vyperia.rpc;

import android.content.*;
import android.os.*;
import org.json.*;
import java.util.UUID;

final class LocalRpc implements RpcTransport {
    static final String PREFIX="com.discord.socialsdk.rpc.";
    interface Events { void status(String status); void ready(); void result(boolean clearing,boolean ok); }
    private final Context ctx;
    private final Handler main;
    private final Events events;
    private IBinder conn;
    private ServiceConnection link;
    private int epoch;
    private boolean ready;
    private String pending;
    private boolean pendingClear;
    private long id;
    LocalRpc(Context ctx, Handler main, Events events) {
        this.ctx=ctx; this.main=main; this.events=events;
    }
    public boolean active(){return ready && conn!=null && conn.isBinderAlive();}
    public boolean connecting(){return link!=null;}
    public void connect(long appId) {
        close(); id=appId;
        final int gen=++epoch;
        final Binder callback=new Binder(){
            @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags) throws RemoteException {
                if(code==INTERFACE_TRANSACTION){if(reply!=null) reply.writeString(PREFIX+"IDiscordRpcCallback");return true;}
                if(code!=1)return super.onTransact(code,data,reply,flags);
                data.enforceInterface(PREFIX+"IDiscordRpcCallback");
                String frame=data.readString();
                if(reply!=null)reply.writeNoException();
                main.post(()->{if(gen==epoch)receive(frame);});
                return true;
            }
        };
        callback.attachInterface(null,PREFIX+"IDiscordRpcCallback");
        link=new ServiceConnection(){
            public void onServiceConnected(ComponentName name,IBinder binder){
                if(gen!=epoch)return;
                Parcel d=Parcel.obtain(),r=Parcel.obtain();
                try{
                    d.writeInterfaceToken(PREFIX+"IDiscordRpcService");
                    d.writeLong(appId);d.writeString("1.10.0");d.writeStrongBinder(callback);
                    if(!binder.transact(1,d,r,0))throw new RemoteException("Unsupported service");
                    r.readException();conn=r.readStrongBinder();
                    if(conn==null)throw new RemoteException("No RPC session");
                    events.status("Connected; waiting for Discord READY");
                    main.postDelayed(()->{if(gen==epoch&&!ready){close();events.status("Discord did not acknowledge the RPC session");}},10000);
                }catch(Exception e){close();events.status("RPC connection failed: "+e.getMessage());}
                finally{d.recycle();r.recycle();}
            }
            public void onServiceDisconnected(ComponentName name){if(gen==epoch){close();events.status("Discord disconnected");}}
            public void onBindingDied(ComponentName name){onServiceDisconnected(name);}
            public void onNullBinding(ComponentName name){onServiceDisconnected(name);}
        };
        try{
            Intent i=new Intent(PREFIX+"IDiscordRpcService").setPackage("com.discord");
            if(!ctx.bindService(i,link,Context.BIND_AUTO_CREATE)){link=null;events.status("Discord RPC service unavailable");}
            else events.status("Connecting to Discord");
        }catch(Exception e){link=null;events.status("Cannot bind Discord: "+e.getMessage());}
    }
    private void receive(String raw){
        try{
            JSONObject obj=new JSONObject(raw);
            String evt=obj.optString("evt");
            if("READY".equals(evt)){ready=true;events.status("Discord RPC ready");events.ready();}
            else if("ERROR".equals(evt)){
                JSONObject data=obj.optJSONObject("data");
                events.status("Discord rejected RPC: "+(data==null?"unknown error":data.optString("message","unknown error")));
                if(pending!=null&&pending.equals(obj.optString("nonce"))){pending=null;events.result(pendingClear,false);}
            }else if("SET_ACTIVITY".equals(obj.optString("cmd")) && obj.optString("nonce").equals(pending)){
                pending=null;events.status(pendingClear?"Presence clear acknowledged by Discord":"Presence acknowledged by Discord");events.result(pendingClear,true);
            }
        }catch(Exception e){events.status("Unrecognized Discord RPC response");}
    }
    public boolean set(String name,String details,String state,long start,String image){
        if(!active())return false;
        try{
            JSONObject act=null;
            if(name!=null){
                act=new JSONObject().put("type",0).put("name",name).put("details",details).put("state",state).put("timestamps",new JSONObject().put("start",start));
                if(image!=null&&!image.isEmpty())act.put("assets",new JSONObject().put("large_image",image).put("large_text",name));
            }
            pending=UUID.randomUUID().toString();pendingClear=name==null;
            JSONObject frame=new JSONObject().put("cmd","SET_ACTIVITY").put("nonce",pending)
                .put("args",new JSONObject().put("pid",android.os.Process.myPid()).put("activity",act==null?JSONObject.NULL:act));
            send(1,frame.toString());return true;
        }catch(Exception e){close();events.status("RPC send failed: "+e.getMessage());return false;}
    }
    private void send(int code,String frame) throws RemoteException{
        Parcel d=Parcel.obtain(),r=Parcel.obtain();
        try{
            d.writeInterfaceToken(PREFIX+"IDiscordRpcConnection");if(frame!=null)d.writeString(frame);
            if(!conn.transact(code,d,r,0))throw new RemoteException("RPC transaction failed");
            r.readException();
        }finally{d.recycle();r.recycle();}
    }
    public void close(){
        ++epoch;ready=false;pending=null;
        if(conn!=null){try{send(2,null);}catch(Exception ignored){}conn=null;}
        if(link!=null){try{ctx.unbindService(link);}catch(Exception ignored){}link=null;}
    }
}
