package com.vyperia.rpc;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.util.*;

public class MainActivity extends Activity{
    private final int bg=0xff15101f, panel=0xff251c34, accent=0xffc6a5ff, muted=0xffbdb0d0;
    private LinearLayout body;
    private TextView status,game,timer,access,battery,liveDetails,iconStatus;
    private ImageView appIcon;
    private String shownPkg="";
    private Button toggle;
    private EditText id,details,state,image;
    private android.content.SharedPreferences p;
    private final Handler h=new Handler();
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void gap(LinearLayout l,int n){View v=new View(this);l.addView(v,new LinearLayout.LayoutParams(1,dp(n)));}
    private LinearLayout card(){LinearLayout l=new LinearLayout(this);l.setOrientation(1);l.setPadding(dp(16),dp(16),dp(16),dp(16));l.setBackground(shape(panel,14));body.addView(l,new LinearLayout.LayoutParams(-1,-2));gap(body,12);return l;}
    private Button button(LinearLayout l,String s,Runnable run){Button b=new Button(this);b.setText(s);b.setAllCaps(false);b.setTextColor(0xff20152e);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(accent));l.addView(b,new LinearLayout.LayoutParams(-1,dp(49)));b.setOnClickListener(v->run.run());return b;}
    private EditText field(LinearLayout l,String hint,String val){EditText e=new EditText(this);e.setTextColor(Color.WHITE);e.setHintTextColor(muted);e.setHint(hint);e.setSingleLine(true);e.setText(val);l.addView(e,new LinearLayout.LayoutParams(-1,dp(53)));return e;}
    @Override public void onCreate(Bundle b){
        super.onCreate(b);p=getSharedPreferences(Monitor.PREF,MODE_PRIVATE);
        getWindow().setStatusBarColor(bg);getWindow().setNavigationBarColor(bg);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);
        body=new LinearLayout(this);body.setOrientation(1);body.setPadding(dp(18),dp(20),dp(18),dp(24));scroll.addView(body);setContentView(scroll);
        TextView brand=text("VYPERIA  /  RPC",13,accent);brand.setTypeface(null,Typeface.BOLD);body.addView(brand);gap(body,7);
        TextView title=text("Your game. Your presence.",26,Color.WHITE);title.setTypeface(null,Typeface.BOLD);body.addView(title);
        body.addView(text("Local Discord Rich Presence - Android",14,muted));gap(body,20);
        LinearLayout live=card();live.addView(text("LIVE ACTIVITY",12,accent));gap(live,8);
        LinearLayout preview=new LinearLayout(this);preview.setGravity(Gravity.CENTER_VERTICAL);live.addView(preview);
        appIcon=new ImageView(this);appIcon.setImageResource(R.drawable.ic_rpc);preview.addView(appIcon,new LinearLayout.LayoutParams(dp(62),dp(62)));
        LinearLayout desc=new LinearLayout(this);desc.setOrientation(1);desc.setPadding(dp(12),0,0,0);preview.addView(desc,new LinearLayout.LayoutParams(0,-2,1));
        game=text("No game detected",23,Color.WHITE);game.setTypeface(null,Typeface.BOLD);desc.addView(game);timer=text("",14,muted);desc.addView(timer);
        liveDetails=text("",14,muted);live.addView(liveDetails);iconStatus=text("",12,muted);live.addView(iconStatus);gap(live,12);
        status=text("Stopped",14,muted);live.addView(status);gap(live,8);toggle=button(live,"Start monitoring",()->{
            if(Monitor.running){p.edit().putBoolean("enabled",false).apply();stopService(new Intent(this,Monitor.class));return;}
            if(!Monitor.allowed(this)){startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));return;}
            if(Monitor.appId(id.getText().toString())==0){id.setError("Enter your registered application ID");return;}
            save();startForegroundService(new Intent(this,Monitor.class));
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
        });
        LinearLayout setup=card();setup.addView(text("DISCORD CONNECTION",12,accent));gap(setup,5);
        setup.addView(text("Use an application ID you own. No token or password is needed.",14,muted));
        id=field(setup,"Discord application ID",p.getString("appId",""));id.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        button(setup,"Save configuration",()->{if(Monitor.appId(id.getText().toString())==0){id.setError("Invalid application ID");return;}save();Toast.makeText(this,"Saved",Toast.LENGTH_SHORT).show();});
        button(setup,"Discord Developer Portal",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://discord.com/developers/applications"))));
        LinearLayout presence=card();presence.addView(text("ACTIVITY CUSTOMIZATION",12,accent));gap(presence,6);
        Switch custom=new Switch(this);custom.setText("Use custom activity details");custom.setTextColor(Color.WHITE);custom.setChecked(p.getBoolean("customDetails",false));presence.addView(custom);
        details=field(presence,"Custom details",p.getString("details","Mobile gaming"));
        state=field(presence,"Custom state",p.getString("state","Playing on Android"));
        details.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        state.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(128)});
        details.setEnabled(custom.isChecked());state.setEnabled(custom.isChecked());
        custom.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean("customDetails",on).apply();details.setEnabled(on);state.setEnabled(on);});
        presence.addView(text("Off: Vyperia manages the game name, details and Android state automatically.",13,muted));gap(presence,12);
        presence.addView(text("MAIN ACTIVITY IMAGE",12,accent));
        RadioGroup modes=new RadioGroup(this);modes.setOrientation(1);presence.addView(modes);
        String[] labels={"Discord application icon (default)","Automatic app icon from Google Play","Custom image"};
        String[] values={"default","auto","custom"};
        String selected=p.getString("iconMode","default");
        for(int n=0;n<labels.length;n++){RadioButton r=new RadioButton(this);r.setId(101+n);r.setText(labels[n]);r.setTextColor(Color.WHITE);modes.addView(r);if(values[n].equals(selected))modes.check(101+n);}
        image=field(presence,"Image asset key or HTTPS URL",p.getString("image",""));
        image.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)});
        image.setEnabled("custom".equals(selected));
        modes.setOnCheckedChangeListener((g,which)->{String mode=values[which-101];p.edit().putString("iconMode",mode).apply();image.setEnabled("custom".equals(mode));});
        presence.addView(text("Automatic icons look up the foreground app package on Google Play. No local icon files are uploaded. Apps without a listing use the Discord icon.",13,muted));
        button(presence,"Save presence settings",()->{savePresence();Toast.makeText(this,"Presence settings saved",Toast.LENGTH_SHORT).show();});
        LinearLayout power=card();power.addView(text("BACKGROUND & BATTERY",12,accent));gap(power,6);
        battery=text("",14,muted);power.addView(battery);
        button(power,"Allow unrestricted battery usage",()->{
            PowerManager pm=getSystemService(PowerManager.class);
            if(pm.isIgnoringBatteryOptimizations(getPackageName()))openBatterySettings();
            else try{startActivity(new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,Uri.parse("package:"+getPackageName())));}catch(Exception e){openBatterySettings();}
        });
        button(power,"Battery optimization settings",()->{try{startActivity(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS));}catch(Exception e){openBatterySettings();}});
        button(power,"App battery / background settings",this::openBatterySettings);
        Switch restart=new Switch(this);restart.setText("Restart monitoring after system kills");restart.setTextColor(Color.WHITE);restart.setChecked(p.getBoolean("restart",false));power.addView(restart);
        restart.setOnCheckedChangeListener((v,on)->{p.edit().putBoolean("restart",on).apply();if(Monitor.running)startForegroundService(new Intent(this,Monitor.class));});
        power.addView(text("On REDMAGIC, allow background activity and auto-start if offered, and lock Vyperia RPC in Recent Apps. Android force-stop and manufacturer task killers can still stop the service.",13,muted));
        LinearLayout settings=card();settings.addView(text("GAME DETECTION",12,accent));gap(settings,6);
        access=text("",14,muted);settings.addView(access);
        button(settings,"Grant usage access",()->startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        Switch auto=new Switch(this);auto.setText("Automatically detect games");auto.setTextColor(Color.WHITE);auto.setChecked(p.getBoolean("auto",true));settings.addView(auto);auto.setOnCheckedChangeListener((v,on)->p.edit().putBoolean("auto",on).apply());
        button(settings,"Choose additional apps",()->choose(false));button(settings,"Exclude apps",()->choose(true));
        settings.addView(text("Only games and explicitly selected apps are shared. Presence clears when you leave a game or lock the phone.",13,muted));
        body.addView(text("Vyperia RPC 1.0.0 - Experimental local transport",12,muted));h.post(refresh);
    }
    private void save(){p.edit().putString("appId",id.getText().toString().trim()).apply();savePresence();}
    private void savePresence(){p.edit().putString("details",details.getText().toString().trim()).putString("state",state.getText().toString().trim()).putString("image",image.getText().toString().trim()).apply();}
    private void openBatterySettings(){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
    private void choose(boolean block){
        String key=block?"deny":"allow";
        Set<String> picked=new HashSet<>(p.getStringSet(key,Collections.emptySet()));
        ArrayList<ResolveInfo> apps=new ArrayList<>(getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        apps.sort(Comparator.comparing(a->a.loadLabel(getPackageManager()).toString(),String.CASE_INSENSITIVE_ORDER));
        ArrayList<String> pkgs=new ArrayList<>(),names=new ArrayList<>();
        for(ResolveInfo a:apps){String pkg=a.activityInfo.packageName;if(pkgs.contains(pkg)||pkg.equals(getPackageName())||pkg.equals("com.discord"))continue;pkgs.add(pkg);names.add(a.loadLabel(getPackageManager())+"\n"+pkg);}
        boolean[] sel=new boolean[pkgs.size()];for(int n=0;n<sel.length;n++)sel[n]=picked.contains(pkgs.get(n));
        new AlertDialog.Builder(this).setTitle(block?"Excluded apps":"Additional tracked apps").setMultiChoiceItems(names.toArray(new String[0]),sel,(d,n,c)->{if(c)picked.add(pkgs.get(n));else picked.remove(pkgs.get(n));}).setPositiveButton("Save",(d,w)->p.edit().putStringSet(key,picked).apply()).setNegativeButton("Cancel",null).show();
    }
    private final Runnable refresh=new Runnable(){public void run(){
        String name=p.getString("detected","");game.setText(name.isEmpty()?"No game detected":name);
        String pkg=p.getString("detectedPkg","");
        if(!pkg.equals(shownPkg)){shownPkg=pkg;try{appIcon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));}catch(Exception e){appIcon.setImageResource(R.drawable.ic_rpc);}}
        liveDetails.setText(name.isEmpty()?"":p.getString("liveDetails","")+" - "+p.getString("liveState",""));
        iconStatus.setText(p.getString("iconStatus",""));
        PowerManager pm=getSystemService(PowerManager.class);
        battery.setText(pm.isIgnoringBatteryOptimizations(getPackageName())?"Battery optimization exemption granted":"Battery optimization enabled - may interrupt monitoring");
        long secs=Math.max(0,System.currentTimeMillis()/1000-p.getLong("start",0));timer.setText(name.isEmpty()?"Waiting for activity":String.format(Locale.ROOT,"%02d:%02d:%02d elapsed",secs/3600,(secs/60)%60,secs%60));
        status.setText(Monitor.running?p.getString("rpcStatus","Starting"):"Stopped");access.setText(Monitor.allowed(MainActivity.this)?"Usage access granted":"Usage access required");toggle.setText(Monitor.running?"Stop monitoring":"Start monitoring");h.postDelayed(this,1000);
    }};
    @Override protected void onDestroy(){h.removeCallbacksAndMessages(null);super.onDestroy();}
}
