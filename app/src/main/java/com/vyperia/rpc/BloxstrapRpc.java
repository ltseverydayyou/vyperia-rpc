package com.vyperia.rpc;

import org.json.JSONObject;
import java.util.function.Function;

final class BloxstrapRpc {
    private String session="",details,state;
    private Long start,end;
    private final Image large=new Image(),small=new Image();
    private boolean accepted;
    void reset(String key){
        if(session.equals(key)&&!key.isEmpty())return;
        session=key;details=state=null;start=end=null;large.reset();small.reset();accepted=false;
    }
    void apply(String json){
        if(session.isEmpty()||json.length()>4096)return;
        try{
            JSONObject message=new JSONObject(json);
            if(!"SetRichPresence".equals(message.optString("command")))return;
            JSONObject data=message.optJSONObject("data");if(data==null)return;
            details=text(data,"details",details);state=text(data,"state",state);
            start=timestamp(data,"timeStart",start);end=timestamp(data,"timeEnd",end);
            large.apply(data.optJSONObject("largeImage"));small.apply(data.optJSONObject("smallImage"));
            accepted=true;
        }catch(Exception ignored){}
    }
    SmartDetail.Rich rich(String defaultArt,Function<String,String> resolve){
        if(!accepted)return null;
        return new SmartDetail.Rich(details,state,start,end,large.url(defaultArt,resolve),large.hover,small.url("",resolve),small.hover);
    }
    private static String text(JSONObject obj,String key,String old){
        Object value=obj.opt(key);
        if(!(value instanceof String text))return old;
        return text.equals("<reset>")?null:Presence.limit(text,128);
    }
    private static Long timestamp(JSONObject obj,String key,Long old){
        Object value=obj.opt(key);
        if(!(value instanceof Number n))return old;
        double v=n.doubleValue();
        long now=System.currentTimeMillis()/1000;
        return Double.isFinite(v)&&v==Math.floor(v)&&(v==0||v>=946684800L&&v<=now+31536000L)?Long.valueOf((long)v):old;
    }
    private static final class Image{
        String asset,hover;
        boolean clear;
        void reset(){asset=hover=null;clear=false;}
        void apply(JSONObject data){
            if(data==null)return;
            if(data.optBoolean("reset",false))reset();
            if(data.optBoolean("clear",false)){clear=true;asset=null;hover=null;return;}
            Object id=data.opt("assetId");
            if(id instanceof Number||id instanceof String){
                String v=id.toString().replaceFirst("^rbxassetid://","");
                if(v.matches("[1-9][0-9]{0,18}")){asset=v;clear=false;}
            }
            hover=text(data,"hoverText",hover);
        }
        String url(String defaultArt,Function<String,String> resolve){
            if(clear)return "";
            if(asset==null)return null;
            String value=SmartDetail.publicArtwork(resolve.apply(asset));
            return value.isEmpty()?defaultArt:value;
        }
    }
}
