package com.vyperia.rpc;
public final class BloxstrapRpcTest {
    static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
    public static void main(String[] args){
        BloxstrapRpc rpc=new BloxstrapRpc();rpc.reset("test");
        rpc.apply("{\"command\":\"SetLaunchData\",\"data\":{\"details\":\"bad\"}}");
        check(rpc.rich("",id->"")==null,"unknown command ignored");
        rpc.apply("{\"command\":\"SetRichPresence\",\"data\":{\"details\":\"Pro Flood Escape\",\"state\":\"Lobby\",\"largeImage\":{\"reset\":true,\"hoverText\":\"Map\"},\"smallImage\":{\"hoverText\":\"Status\"}}}");
        var r=rpc.rich("",id->"");
        check(r.details().equals("Pro Flood Escape")&&r.state().equals("Lobby"),"live PFE shape");
        rpc.apply("{\"command\":\"SetRichPresence\",\"data\":{\"state\":\"Playing\",\"timeStart\":1798805830,\"timeEnd\":1798805890,\"largeImage\":{\"assetId\":12345678},\"smallImage\":{\"assetId\":\"rbxassetid://98765432\"}}}");
        r=rpc.rich("",id->"https://tr.rbxcdn.com/"+id);
        check(r.details().equals("Pro Flood Escape")&&r.state().equals("Playing"),"partial updates");
        check(r.start()==1798805830L&&r.end()==1798805890L,"timestamps");
        check(r.large().endsWith("12345678")&&r.small().endsWith("98765432"),"public images");
        var d=new SmartDetail("PFE","Creator","https://tr.rbxcdn.com/default","x",0,10,r);
        var base=new Presence("Roblox","","",10,"default",0);
        check(d.decorate(base,true,true).end()==1798805890L&&d.decorate(base,true,true).smallImage().endsWith("98765432"),"Discord payload");
        check(d.decorate(base,false,false).end()==0&&d.decorate(base,false,false).smallImage().isEmpty(),"art and timer gates");
        rpc.apply("{\"command\":\"SetRichPresence\",\"data\":{\"details\":\"<reset>\",\"state\":\"\",\"timeStart\":0,\"largeImage\":{\"clear\":true},\"smallImage\":{\"reset\":true}}}");
        r=rpc.rich("",id->"");
        check(r.details()==null&&r.state().isEmpty()&&r.start()==0&&r.large().isEmpty()&&r.small()==null,"clear and reset");
        rpc.reset("next");check(rpc.rich("",id->"")==null,"new session clears");
        rpc.apply("{\"command\":\"SetRichPresence\",\"data\":{\"largeImage\":{\"assetId\":\"https://evil.example/\"},\"timeStart\":-5}}");
        r=rpc.rich("",id->{throw new AssertionError("unsafe request");});check(r.large()==null&&r.start()==null,"untrusted values ignored");
    }
}
