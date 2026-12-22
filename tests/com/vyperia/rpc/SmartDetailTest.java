package com.vyperia.rpc;
public final class SmartDetailTest {
 static void check(boolean ok,String name){if(!ok)throw new AssertionError(name);System.out.println("PASS "+name);}
 public static void main(String[] args){
  var j=SmartDetail.latestJoin("J 100.100 105683905207382 10782388138\n");
  check(j!=null&&j.place().equals("105683905207382")&&j.universe().equals("10782388138"),"Roblox exact IDs");
  check(SmartDetail.latestJoin("J 100.100 105683905207382 10782388138\nL 110.2")==null,"Roblox leave clears");
  check(SmartDetail.latestJoin("J 100.1 105683905207382 10782388138\nL 102.2\nJ 105.3 12345678 23456789").universe().equals("23456789"),"Roblox teleport / new join");
  check(SmartDetail.latestJoin("unknown raw log token text")==null,"Unrecognized log ignored");
  check(SmartDetail.feed(false,"creator","Avatar of creator","private message","",1)==null,"Non-feed ignored");
  check(SmartDetail.feed(true,"creator","Avatar of other","text","",1)==null,"Creator mismatch ignored");
  var t=SmartDetail.feed(true,"Creator","Avatar of Creator","","Music",1);
  check(t!=null&&t.title().equals("Sound: Music")&&t.creator().equals("Creator"),"TikTok sound fallback");
  check(SmartDetail.feed(true,"Creator","Avatar of Creator","Caption","Music",1).title().equals("Caption"),"TikTok visible caption");
  check(SmartDetail.publicArtwork("https://tr.rbxcdn.com/game.png").length()>0,"Public Roblox art accepted");
  check(SmartDetail.publicArtwork("content://private/foo").isEmpty(),"Local art rejected");
  check(SmartDetail.publicArtwork("https://i.scdn.co/token?sig=secret").isEmpty(),"Token-bearing artwork rejected");
  Presence base=new Presence("Roblox","original","On Android",11,"default",0);
  var d=new SmartDetail("Armor Mayhem","infinite cat gen","https://tr.rbxcdn.com/game.png","x",0,123);
  check(d.decorate(base,false,false).image().equals("default")&&d.decorate(base,false,false).start()==0,"Artwork and timer opt-in");
  check(d.decorate(base,true,true).start()==123&&d.decorate(base,true,true).state().equals("By infinite cat gen"),"Detailed game presence");
 }
}
