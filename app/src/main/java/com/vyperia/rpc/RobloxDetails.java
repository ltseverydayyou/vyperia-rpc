package com.vyperia.rpc;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import org.json.*;

/** Root is optional, requested only after the user enables this integration. */
final class RobloxDetails {
    record Result(SmartDetail detail,String status) {}
    private String cachedUniverse="", game="", creator="", art="";
    private long expire;
    private final BloxstrapRpc rpc=new BloxstrapRpc();
    // Filter in the child process: only J timestamp placeId universeId or L timestamp leave it.
    static final String SCAN = """
        p=$(pidof com.roblox.client | awk '{print $1}')
        [ -n "$p" ] || exit 0
        boot=$(awk '$1=="btime"{print $2}' /proc/stat)
        ticks=$(getconf CLK_TCK)
        [ -n "$boot" ] && [ -n "$ticks" ] || exit 1
        start=$(awk -v b="$boot" -v h="$ticks" '{printf "%.0f", b+$22/h}' /proc/"$p"/stat)
        logcat -d --pid="$p" -v epoch -s Roblox:I ExperienceSession:I | awk -v start="$start" -v rpc=RPC_ENABLED '
        { if ($1+0<start) next; l=tolower($0)
          if (l ~ /\\[flog::output\\].*! joining game/) { event=""; n=0; last=""; active=0 }
          if (l ~ /\\[flog::gamejoinloadtime\\]/ && l ~ /placeid[[:space:]"=:]+[0-9]+/ && l ~ /universeid[[:space:]"=:]+[0-9]+/) {
            match(l,/placeid[[:space:]"=:]+[0-9]+/); p=substr(l,RSTART,RLENGTH); gsub(/[^0-9]/,"",p)
            match(l,/universeid[[:space:]"=:]+[0-9]+/); u=substr(l,RSTART,RLENGTH); gsub(/[^0-9]/,"",u)
            if (length(p)>=5 && length(u)>=5) {event="J " $1 " " p " " u; n=0; last=""; active=1}
          } else if ((l ~ /experiencesession[[:space:]]*:/ && l ~ /leave/ && l ~ /game/) || l ~ /\\[flog::network\\].*time to disconnect replication data/) {event="L " $1; n=0; last=""; active=0}
          else if (active && rpc && match($0,/\\[FLog::(CreatorOutput|Output)\\] \\[BloxstrapRPC\\] /)) {
            payload=substr($0,RSTART+RLENGTH)
            if (length(payload)<=4096 && payload!=last) {lines[n%32]="R " payload;n++;last=payload}
          }
        }
        END {if(event!="") print event; for(i=(n>32?n-32:0);i<n;i++) print lines[i%32]}'
        """;
    Result read(){return read(false,false);}
    Result read(boolean custom,boolean artwork) {
        SmartDetail.Join join;
        String events;
        try {events=rootEvents(custom);join=SmartDetail.latestJoin(events);}
        catch(Exception e){return new Result(null,"Roblox: grant Vyperia RPC root in KernelSU, or use ordinary app presence.");}
        if(join==null){rpc.reset("");return new Result(null,"Roblox: no current game detected.");}
        long now=System.currentTimeMillis();
        if(join.timestamp()>now/1000+60)return new Result(null,"Roblox: checking game activity.");
        try {
            if(!join.universe().equals(cachedUniverse)||now>=expire){
                JSONObject g=get("https://games.roblox.com/v1/games?universeIds="+join.universe());
                JSONArray data=g.optJSONArray("data");
                JSONObject item=data==null?null:data.optJSONObject(0);
                if(item==null||!join.universe().equals(item.optString("id"))||item.optString("name").isEmpty())
                    return new Result(null,"Roblox: game metadata unavailable.");
                String name=item.optString("name");JSONObject c=item.optJSONObject("creator");
                String author=c==null?"":c.optString("name");
                String image="";
                try{
                    JSONObject icons=get("https://thumbnails.roblox.com/v1/games/icons?universeIds="+join.universe()+"&returnPolicy=PlaceHolder&size=512x512&format=Png&isCircular=false");
                    JSONArray arr=icons.optJSONArray("data");JSONObject i=arr==null?null:arr.optJSONObject(0);
                    if(i!=null&&"Completed".equals(i.optString("state"))&&join.universe().equals(i.optString("targetId")))image=SmartDetail.publicArtwork(i.optString("imageUrl"));
                }catch(Exception ignored){}
                cachedUniverse=join.universe();game=name;creator=author;art=image;expire=now+600_000;
            }
            String key="roblox:"+join.place()+":"+join.timestamp();
            rpc.reset(custom?key:"");
            if(custom)for(String line:events.split("\\R"))if(line.startsWith("R "))rpc.apply(line.substring(2));
            SmartDetail.Rich rich=custom?rpc.rich(art,artwork?this::assetArtwork:id->""):null;
            return new Result(new SmartDetail(game,creator,art,key,SmartDetail.PLAYING,join.timestamp(),rich),rich==null?"Roblox game metadata available.":"Roblox BloxstrapRPC active.");
        }catch(Exception e){return new Result(null,"Roblox: public metadata temporarily unavailable.");}
    }
    static String rootEvents(boolean custom) throws Exception {
        Process p=new ProcessBuilder("su","-c",SCAN.replace("RPC_ENABLED",custom?"1":"0")).redirectErrorStream(true).start();
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        Thread reader=new Thread(()->{
            try(InputStream in=p.getInputStream()){byte[] b=new byte[512];int n;while((n=in.read(b))!=-1)if(bytes.size()+n<=150000)bytes.write(b,0,n);}catch(IOException ignored){}
        });
        reader.start();
        try{
            if(!p.waitFor(9,TimeUnit.SECONDS)){p.destroyForcibly();throw new IOException("Root timeout");}
            reader.join(1000);
            if(p.exitValue()!=0)throw new IOException("Root unavailable");
            // Refuse to use any unexpected child output.
            String out=bytes.toString(StandardCharsets.UTF_8.name());StringBuilder clean=new StringBuilder();
            for(String l:out.split("\\R"))if(l.matches("J [0-9.]+ [0-9]{5,20} [0-9]{5,20}|L [0-9.]+")||(custom&&l.startsWith("R ")&&l.length()<=4098))clean.append(l).append('\n');
            return clean.toString();
        }finally{if(p.isAlive())p.destroyForcibly();}
    }
    private final java.util.HashMap<String,Long> retryArtwork=new java.util.HashMap<>();
    private final java.util.LinkedHashMap<String,String> imageCache=new java.util.LinkedHashMap<>(16,.75f,true);
    private String assetArtwork(String id){
        if(imageCache.containsKey(id))return imageCache.get(id);
        long now=System.currentTimeMillis();if(retryArtwork.getOrDefault(id,0L)>now)return "";
        if(retryArtwork.size()>64)retryArtwork.clear();retryArtwork.put(id,now+60000);
        try{
            JSONObject response=get("https://thumbnails.roblox.com/v1/assets?assetIds="+id+"&returnPolicy=PlaceHolder&size=420x420&format=Png&isCircular=false");
            JSONArray list=response.optJSONArray("data");JSONObject first=list==null?null:list.optJSONObject(0);
            String url=first!=null&&"Completed".equals(first.optString("state"))&&id.equals(first.optString("targetId"))?SmartDetail.publicArtwork(first.optString("imageUrl")):"";
            if(!url.isEmpty()){imageCache.put(id,url);if(imageCache.size()>32)imageCache.remove(imageCache.keySet().iterator().next());}
            return url;
        }catch(Exception e){return "";}
    }
    static JSONObject get(String address)throws Exception {
        URI u=new URI(address);
        if(!"https".equals(u.getScheme())||!("games.roblox.com".equals(u.getHost())||"thumbnails.roblox.com".equals(u.getHost())))throw new SecurityException("Invalid host");
        HttpURLConnection c=(HttpURLConnection)u.toURL().openConnection();
        c.setConnectTimeout(5000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
        c.setRequestProperty("Accept","application/json");
        try {
            if(c.getResponseCode()!=200)throw new IOException("Metadata unavailable");
            try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;ByteArrayOutputStream o=new ByteArrayOutputStream();while((n=in.read(b))!=-1){if(o.size()+n>100_000)throw new IOException("Too large");o.write(b,0,n);}return new JSONObject(o.toString(StandardCharsets.UTF_8.name()));}
        }finally{c.disconnect();}
    }
}
