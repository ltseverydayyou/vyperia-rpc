package com.vyperia.rpc;

import android.content.ComponentName;
import android.content.Context;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.service.notification.NotificationListenerService;
import java.util.List;

/** Notification access is used only to see active MediaSession APIs. Notification contents are not read. */
public final class MediaDetails extends NotificationListenerService {
    private static volatile boolean connected;
    @Override public void onListenerConnected(){connected=true;}
    @Override public void onListenerDisconnected(){connected=false;}
    static boolean connected(){return connected;}
    static SmartDetail read(Context c,String pkg) {
        if(!connected)return null;
        try {
            MediaSessionManager mgr=c.getSystemService(MediaSessionManager.class);
            if(mgr==null)return null;
            List<MediaController> sessions=mgr.getActiveSessions(new ComponentName(c,MediaDetails.class));
            for(MediaController mc:sessions){
                if(pkg!=null&&!pkg.equals(mc.getPackageName()))continue;
                if(SmartDetail.tiktok(mc.getPackageName())||"com.roblox.client".equals(mc.getPackageName()))continue;
                PlaybackState st=mc.getPlaybackState();MediaMetadata m=mc.getMetadata();
                if(st==null||m==null||!(st.getState()==PlaybackState.STATE_PLAYING||st.getState()==PlaybackState.STATE_BUFFERING))continue;
                String title=first(m,MediaMetadata.METADATA_KEY_DISPLAY_TITLE,MediaMetadata.METADATA_KEY_TITLE);
                if(title.isEmpty())continue;
                String artist=first(m,MediaMetadata.METADATA_KEY_ARTIST,MediaMetadata.METADATA_KEY_ALBUM_ARTIST,MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE);
                String art=first(m,MediaMetadata.METADATA_KEY_ART_URI,MediaMetadata.METADATA_KEY_ALBUM_ART_URI,MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI);
                String name=mc.getPackageName().toLowerCase(java.util.Locale.ROOT);
                int type=name.contains("music")||name.contains("spotify")||name.contains("soundcloud")||name.contains("deezer")||name.contains("tidal")?SmartDetail.LISTENING:SmartDetail.WATCHING;
                return new SmartDetail(title,artist,art,mc.getPackageName()+":"+title+":"+artist,type,System.currentTimeMillis()/1000);
            }
        }catch(RuntimeException ignored){}
        return null;
    }
    private static String first(MediaMetadata m,String...keys){for(String k:keys){String v=m.getString(k);if(v!=null&&!v.trim().isEmpty())return v;}return "";}
}
