package com.vyperia.rpc;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Resolves only public launcher activity resources; never changes component state. */
final class LauncherIcons {
    record Choice(String component, int resource, String label, boolean enabled) {
        String key() { return component + ":" + resource; }
    }
    private LauncherIcons() {}
    private static Intent intent(String pkg) {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setPackage(pkg);
    }
    private static String label(String component) {
        String simple=component.substring(component.lastIndexOf('.')+1);
        String clean=simple.replaceFirst("(?i)^(launcher(activity|alias)?|appicon|icon|mainactivity)", "")
            .replaceFirst("(?i)(launcher(activity|alias)?|activity|alias|icon)$", "")
            .replaceAll("([a-z])([A-Z0-9])", "$1 $2").replace('_',' ').trim();
        return clean.isEmpty() ? "Default" : clean;
    }
    private static Choice choice(ResolveInfo info, boolean enabled) {
        String component=info.activityInfo.name;
        return new Choice(component,info.activityInfo.getIconResource(),label(component),enabled);
    }
    static Choice current(Context ctx,String pkg) {
        if(pkg.isEmpty())return new Choice("",0,"Default",true);
        PackageManager pm=ctx.getPackageManager();
        try {
            List<ResolveInfo> enabled=pm.queryIntentActivities(intent(pkg),0);
            if(!enabled.isEmpty())return choice(enabled.get(0),true);
            ApplicationInfo app=pm.getApplicationInfo(pkg,0);
            return new Choice("",app.icon,"Default",true);
        }catch(Exception e){return new Choice("",0,"Default",true);}
    }
    static List<Choice> choices(Context ctx,String pkg) {
        ArrayList<Choice> out=new ArrayList<>();
        if(pkg.isEmpty())return out;
        PackageManager pm=ctx.getPackageManager();
        Set<String> enabled=new HashSet<>();
        Set<Integer> icons=new HashSet<>();
        try {
            for(ResolveInfo info:pm.queryIntentActivities(intent(pkg),0))enabled.add(info.activityInfo.name);
            Choice active=current(ctx,pkg);
            if(!active.component().isEmpty()&&active.resource()!=0){out.add(active);icons.add(active.resource());}
            for(ResolveInfo info:pm.queryIntentActivities(intent(pkg),PackageManager.MATCH_DISABLED_COMPONENTS)){
                if(!pkg.equals(info.activityInfo.packageName))continue;
                Choice c=choice(info,enabled.contains(info.activityInfo.name));
                if(c.resource()!=0&&icons.add(c.resource()))out.add(c);
            }
        }catch(Exception ignored){}
        return out;
    }
    static Choice select(Context ctx,String pkg,String forced) {
        if(forced!=null&&!forced.isEmpty()) {
            for(Choice c:choices(ctx,pkg))if(c.component().equals(forced))return c;
        }
        return current(ctx,pkg);
    }
    static Drawable drawable(Context ctx,String pkg,Choice choice) {
        if(!pkg.isEmpty())try{
            PackageManager pm=ctx.getPackageManager();
            ApplicationInfo app=pm.getApplicationInfo(pkg,0);
            if(choice.resource()!=0){
                Drawable drawable=pm.getDrawable(pkg,choice.resource(),app);
                if(drawable!=null)return drawable;
            }
            return pm.getApplicationIcon(pkg);
        }catch(Exception ignored){}
        return ctx.getDrawable(R.drawable.ic_rpc);
    }
}
