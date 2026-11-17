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
    private TextView status,game,timer,access,battery,liveDetails,iconStatus,socialStatus;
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
        body.addView(text("Discord Rich Presence - Android",14,muted));gap(body,20);
        LinearLayout live=card();live.addView(text("LIVE ACTIVITY",12,accent));gap(live,8);
        LinearLayout preview=new LinearLayout(this);preview.setGravity(Gravity.CENTER_VERTICAL);live.addView(preview);
        appIcon=new ImageView(this);appIcon.setImageResource(R.drawable.ic_rpc);preview.addView(appIcon,new LinearLayout.LayoutParams(dp(62),dp(62)));
        LinearLayout desc=new LinearLayout(this);desc.setOrientation(1);desc.setPadding(dp(12),0,0,0);preview.addView(desc,new LinearLayout.LayoutParams(0,-2,1));
        game=text("No game detected",23,Color.WHITE);game.setTypeface(null,Typeface.BOLD);desc.addView(game);timer=text("",14,muted);desc.addView(timer);
        liveDetails=text("",14,muted);live.addView(liveDetails);iconStatus=text("",12,muted);live.addView(iconStatus);gap(live,12);
        status=text("Stopped",14,muted);live.addView(status);gap(live,8);toggle=button(live,"Start monitoring",()->{
            if(Monitor.running){rpcAction(Monitor.STOP);return;}
            if(!consented()){requestConsent();return;}
            if(!Monitor.allowed(this)){startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));return;}
            if(standalone()){if(!SocialNative.available(this)||SocialNative.authState()!=2){Toast.makeText(this,"Link Discord first",Toast.LENGTH_LONG).show();return;}}else if(Monitor.appId(id.getText().toString())==0){id.setError("Enter your registered application ID");return;}
            save();startForegroundService(new Intent(this,Monitor.class));
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},8);
        });
        button(live,"Clear Discord activity & stop",()->rpcAction(Monitor.CLEAR));
        button(live,"Restart RPC connection",()->rpcAction(Monitor.RESTART));
        live.addView(text("Clear removes this RPC session, even if monitoring is stopped. Other Discord sessions and native activities must be cleared in Discord.",13,muted));
        LinearLayout setup=card();setup.addView(text("DISCORD CONNECTION",12,accent));gap(setup,5);
        setup.addView(text("Use an application ID you own. No token or password is needed.",14,muted));
        id=field(setup,"Discord application ID",p.getString("appId",""));id.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        button(setup,"Save configuration",()->{if(Monitor.appId(id.getText().toString())==0){id.setError("Invalid application ID");return;}save();Toast.makeText(this,"Saved",Toast.LENGTH_SHORT).show();});
        button(setup,"Discord Developer Portal",()->startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://discord.com/developers/applications"))));
        if(SocialNative.available(this)){
            SocialNative.init(this);
            LinearLayout social=card();social.addView(text("STANDALONE RPC (PREVIEW)",12,accent));gap(social,6);
            Switch standalone=new Switch(this);standalone.setText("Use authenticated standalone RPC");standalone.setTextColor(Color.WHITE);standalone.setChecked(standalone());social.addView(standalone);
            standalone.setOnCheckedChangeListener((v,on)->{p.edit().putString("connectionMode",on?"standalone":"local").apply();});
            socialStatus=text("Not linked",14,muted);social.addView(socialStatus);
            button(social,"Link Discord account",()->{
                if(Monitor.running){Toast.makeText(this,"Stop monitoring before linking",Toast.LENGTH_LONG).show();return;}
                if(!consented()){requestConsent();return;}
                if(!SocialNative.init(this)){Toast.makeText(this,"Social SDK initialization failed",Toast.LENGTH_LONG).show();return;}
                new AlertDialog.Builder(this).setTitle("Authorize Vyperia RPC")
                    .setMessage("Link your own Discord account to let this app publish your selected activity and optionally change your online status. Authorization stays on this device. You can stop monitoring or revoke access at any time.")
                    .setPositiveButton("Continue to Discord",(d,w)->{SocialNative.authorize(SocialNative.appId(this));SocialNative.startPump();})
                    .setNegativeButton("Cancel",null).show();
            });
            button(social,"Forget linked session",()->{
                if(Monitor.running){Toast.makeText(this,"Stop monitoring before forgetting the session",Toast.LENGTH_LONG).show();return;}
                SocialNative.forget();
            });
            social.addView(text("Online status while connected",14,Color.WHITE));
            social.addView(text("Choosing a status explicitly allows Vyperia to set your Discord online status while this connection is active. Leave the first option selected to avoid changing it.",13,muted));
            Spinner online=new Spinner(this);
            String[] statuses={"Do not change status","Online","Idle","Do not disturb","Invisible"};
            ArrayAdapter<String> statusAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,statuses);
            statusAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);online.setAdapter(statusAdapter);
            online.setSelection(Math.max(0,Math.min(4,p.getInt("socialStatus",-1)+1)));social.addView(online);
            online.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
                public void onItemSelected(android.widget.AdapterView<?> parent,View view,int index,long itemId){p.edit().putInt("socialStatus",index-1).apply();}
                public void onNothingSelected(android.widget.AdapterView<?> parent){}
            });
            social.addView(text("Discord uses this application's registered name. The detected game is shown in the details. Uses the official Discord authorization screen. Linking is held in memory and must be repeated after the process is killed. Disconnecting ends this app's session. Status changes may remain in Discord until you change them again.",13,muted));
        }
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
        String[] labels={"Discord application icon (default)","Automatic installed app icon","Custom image"};
        String[] values={"default","auto","custom"};
        String selected=p.getString("iconMode","default");
        if("auto".equals(selected)&&!p.getBoolean("iconUploadConsent",false)){selected="default";p.edit().putString("iconMode","default").apply();}
        for(int n=0;n<labels.length;n++){RadioButton r=new RadioButton(this);r.setId(101+n);r.setText(labels[n]);r.setTextColor(Color.WHITE);modes.addView(r);if(values[n].equals(selected))modes.check(101+n);}
        image=field(presence,"Image asset key or HTTPS URL",p.getString("image",""));
        image.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)});
        image.setEnabled("custom".equals(selected));
        modes.setOnCheckedChangeListener((g,which)->{
            if(which<101||which>103)return;
            String mode=values[which-101];
            if("auto".equals(mode)&&!p.getBoolean("iconUploadConsent",false)){
                new AlertDialog.Builder(this).setTitle("Use installed app icons?")
                    .setMessage("Discord requires a public image URL. Vyperia will render the detected app's icon and upload only that PNG to Litterbox (Catbox) for up to 72 hours. Anyone with the URL can view it. No APK, app name, package name or account credentials are uploaded. The host can see your IP. This is optional.")
                    .setPositiveButton("Enable icon uploads",(d,w)->{p.edit().putBoolean("iconUploadConsent",true).putString("iconMode","auto").apply();image.setEnabled(false);})
                    .setNegativeButton("Cancel",(d,w)->modes.check(101)).setOnCancelListener(d->modes.check(101)).show();
                return;
            }
            p.edit().putString("iconMode",mode).apply();image.setEnabled("custom".equals(mode));
        });
        button(presence,"Disable icon uploads",()->{p.edit().putBoolean("iconUploadConsent",false).putString("iconMode","default").apply();modes.check(101);image.setEnabled(false);});
        presence.addView(text("Automatic mode uses the actual installed icon, including sideloaded apps. A temporary public URL is required. If hosting fails, Discord uses its application icon.",13,muted));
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
        gap(settings,8);
        settings.addView(text("Background activity grace period",15,Color.WHITE));
        Spinner grace=new Spinner(this);
        String[] options={"Off - clear when no longer visible","30 seconds (default)","2 minutes","5 minutes"};
        int[] seconds={0,30,120,300};
        ArrayAdapter<String> graceAdapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,options);
        graceAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);grace.setAdapter(graceAdapter);
        int value=p.getInt("backgroundGrace",30),pos=1;
        for(int n=0;n<seconds.length;n++)if(seconds[n]==value)pos=n;
        grace.setSelection(pos);settings.addView(grace,new LinearLayout.LayoutParams(-1,dp(48)));
        grace.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener(){
            public void onItemSelected(android.widget.AdapterView<?> parent,View view,int index,long itemId){p.edit().putInt("backgroundGrace",seconds[index]).apply();}
            public void onNothingSelected(android.widget.AdapterView<?> parent){}
        });
        settings.addView(text("Floating windows and split screen no longer interrupt visible games. The grace period keeps your activity during short background switches; locking the phone clears it immediately.",13,muted));
        LinearLayout legal=card();legal.addView(text("PRIVACY & LICENSES",12,accent));gap(legal,5);
        button(legal,"Privacy policy",()->openInfo("https://gitlab.com/ltseverydayyou/vyperia-rpc/-/blob/main/PRIVACY.md"));
        button(legal,"Discord terms",()->openInfo("https://discord.com/terms"));
        button(legal,"Third-party license notices",()->showAsset("Discord-SDK-Notices.txt","Third-party license notices"));
        body.addView(text("Vyperia RPC 1.0.1 - Standalone RPC preview",12,muted));h.post(refresh);
    }
    private boolean consented(){return p.getBoolean("rpcConsentV1",false);}
    private void openInfo(String url){startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(url)));}
    private void requestConsent(){
        new AlertDialog.Builder(this).setTitle("Before using Discord RPC")
            .setMessage("I confirm that I meet Discord's minimum age in my country (at least 13), agree to Discord's terms, and understand that this app reads Android activity locally and shares the selected activity with Discord. I can stop monitoring or revoke access at any time.")
            .setPositiveButton("I agree",(d,w)->{p.edit().putBoolean("rpcConsentV1",true).apply();Toast.makeText(this,"Consent saved. Continue with setup.",Toast.LENGTH_SHORT).show();})
            .setNeutralButton("Privacy policy",(d,w)->openInfo("https://gitlab.com/ltseverydayyou/vyperia-rpc/-/blob/main/PRIVACY.md"))
            .setNegativeButton("Cancel",null).show();
    }
    private void showAsset(String file,String title){
        try(java.io.InputStream in=getAssets().open(file);java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){
            byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);
            ScrollView scroll=new ScrollView(this);TextView content=text(out.toString("UTF-8"),13,Color.WHITE);content.setPadding(dp(16),dp(12),dp(16),dp(12));scroll.addView(content);
            new AlertDialog.Builder(this).setTitle(title).setView(scroll).setPositiveButton("Close",null).show();
        }catch(Exception e){Toast.makeText(this,"Notices unavailable",Toast.LENGTH_SHORT).show();}
    }
    private void save(){p.edit().putString("appId",id.getText().toString().trim()).apply();savePresence();}
    private void savePresence(){p.edit().putString("details",details.getText().toString().trim()).putString("state",state.getText().toString().trim()).putString("image",image.getText().toString().trim()).apply();}
    private void openBatterySettings(){startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.parse("package:"+getPackageName())));}
    private boolean standalone(){return SocialNative.available(this)&&"standalone".equals(p.getString("connectionMode","local"));}
    private void rpcAction(String action){
        if(Monitor.RESTART.equals(action)&&!consented()){requestConsent();return;}
        if(standalone()&&SocialNative.authState()!=2){Toast.makeText(this,"Link Discord first",Toast.LENGTH_LONG).show();return;}
        if(!standalone()&&Monitor.appId(p.getString("appId",""))==0){Toast.makeText(this,"Save your Discord application ID first",Toast.LENGTH_LONG).show();return;}
        startForegroundService(new Intent(this,Monitor.class).setAction(action));
    }
    private void choose(boolean block){
        String key=block?"deny":"allow";
        Set<String> picked=new HashSet<>(p.getStringSet(key,Collections.emptySet()));
        PackageManager pm=getPackageManager();
        ArrayList<ResolveInfo> apps=new ArrayList<>(pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0));
        apps.sort(Comparator.comparing(a->a.loadLabel(pm).toString(),String.CASE_INSENSITIVE_ORDER));
        ArrayList<ResolveInfo> all=new ArrayList<>(),visible=new ArrayList<>();
        Set<String> seen=new HashSet<>();
        for(ResolveInfo a:apps){String pkg=a.activityInfo.packageName;if(pkg.equals(getPackageName())||pkg.equals("com.discord")||!seen.add(pkg))continue;all.add(a);}
        visible.addAll(all);
        LinearLayout wrap=new LinearLayout(this);wrap.setOrientation(1);wrap.setPadding(dp(12),0,dp(12),0);
        EditText search=field(wrap,"Search apps or package names","");
        TextView count=text("",13,muted);wrap.addView(count);
        ListView list=new ListView(this);wrap.addView(list,new LinearLayout.LayoutParams(-1,dp(380)));
        BaseAdapter adapter=new BaseAdapter(){
            public int getCount(){return visible.size();}
            public Object getItem(int n){return visible.get(n);}
            public long getItemId(int n){return n;}
            public View getView(int n,View old,ViewGroup parent){
                ResolveInfo a=visible.get(n);String pkg=a.activityInfo.packageName;
                LinearLayout row=new LinearLayout(MainActivity.this);row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(6),dp(7),dp(6),dp(7));
                ImageView icon=new ImageView(MainActivity.this);try{icon.setImageDrawable(pm.getApplicationIcon(pkg));}catch(Exception e){icon.setImageResource(R.drawable.ic_rpc);}
                row.addView(icon,new LinearLayout.LayoutParams(dp(42),dp(42)));
                LinearLayout labels=new LinearLayout(MainActivity.this);labels.setOrientation(1);labels.setPadding(dp(12),0,dp(6),0);row.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
                labels.addView(text(a.loadLabel(pm).toString(),15,Color.WHITE));labels.addView(text(pkg,11,muted));
                CheckBox check=new CheckBox(MainActivity.this);check.setChecked(picked.contains(pkg));check.setClickable(false);check.setFocusable(false);row.addView(check);
                row.setOnClickListener(v->{if(!picked.add(pkg))picked.remove(pkg);check.setChecked(picked.contains(pkg));count.setText(picked.size()+" selected");});
                return row;
            }
        };
        list.setAdapter(adapter);count.setText(picked.size()+" selected");
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int st,int c,int a){}
            public void onTextChanged(CharSequence s,int st,int before,int c){String q=s.toString().toLowerCase(Locale.ROOT);visible.clear();for(ResolveInfo a:all)if(a.loadLabel(pm).toString().toLowerCase(Locale.ROOT).contains(q)||a.activityInfo.packageName.toLowerCase(Locale.ROOT).contains(q))visible.add(a);adapter.notifyDataSetChanged();}
            public void afterTextChanged(android.text.Editable e){}
        });
        new AlertDialog.Builder(this).setTitle(block?"Excluded apps":"Additional tracked apps").setView(wrap).setPositiveButton("Save",(d,w)->p.edit().putStringSet(key,picked).apply()).setNegativeButton("Cancel",null).show();
    }
    private final Runnable refresh=new Runnable(){public void run(){
        if(socialStatus!=null)socialStatus.setText(SocialNative.status());
        String name=p.getString("detected","");game.setText(name.isEmpty()?"No game detected":name);
        String pkg=p.getString("detectedPkg","");
        if(!pkg.equals(shownPkg)){shownPkg=pkg;try{appIcon.setImageDrawable(getPackageManager().getApplicationIcon(pkg));}catch(Exception e){appIcon.setImageResource(R.drawable.ic_rpc);}}
        liveDetails.setText(name.isEmpty()?"":p.getString("liveDetails","")+" - "+p.getString("liveState",""));
        iconStatus.setText(p.getString("iconStatus",""));
        PowerManager pm=getSystemService(PowerManager.class);
        battery.setText(pm.isIgnoringBatteryOptimizations(getPackageName())?"Battery optimization exemption granted":"Battery optimization enabled - may interrupt monitoring");
        long secs=Math.max(0,System.currentTimeMillis()/1000-p.getLong("start",0));timer.setText(name.isEmpty()?"Waiting for activity":String.format(Locale.ROOT,"%02d:%02d:%02d elapsed",secs/3600,(secs/60)%60,secs%60));
        status.setText(p.getString("rpcStatus",Monitor.running?"Starting":"Stopped"));access.setText(Monitor.allowed(MainActivity.this)?"Usage access granted":"Usage access required");toggle.setText(Monitor.running?"Stop monitoring":"Start monitoring");h.postDelayed(this,1000);
    }};
    @Override protected void onDestroy(){h.removeCallbacksAndMessages(null);super.onDestroy();}
}
