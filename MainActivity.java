package com.chargex.battery;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import java.util.Locale;

public class MainActivity extends Activity {
    private static final String CHANNEL = "chargex_live";
    private TextView percent, status, estimate, power, current, voltage, temp, health, targetLabel;
    private EditText targetInput;
    private CheckBox alarmToggle, notificationToggle;
    private BroadcastReceiver batteryReceiver;

    private int dp(float v) { return (int)(v * getResources().getDisplayMetrics().density + 0.5f); }
    private TextView text(String s, int size, int color, boolean bold) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size); t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }
    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l;
    }
    private LinearLayout card() {
        LinearLayout c = column(); c.setPadding(dp(16),dp(14),dp(16),dp(14));
        c.setBackgroundColor(Color.rgb(15,22,19));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2); p.bottomMargin=dp(12); c.setLayoutParams(p);
        return c;
    }
    private void add(LinearLayout parent, View v, int bottom) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1,-2); p.bottomMargin=dp(bottom); parent.addView(v,p);
    }

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(Color.rgb(5,8,7));
        getWindow().setNavigationBarColor(Color.rgb(5,8,7));
        buildUi();
        createChannel();
        batteryReceiver = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { update(i); } };
        registerReceiver(batteryReceiver, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission("android.permission.POST_NOTIFICATIONS") != 0)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 10);
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this); scroll.setBackgroundColor(Color.rgb(5,8,7));
        scroll.setFitsSystemWindows(true);
        LinearLayout root = column(); root.setPadding(dp(18),dp(18),dp(18),dp(24)); scroll.addView(root);
        TextView title = text("⚡ ChargeX",28,0xFF00E58A,true); add(root,title,2);
        add(root,text("BATTERY MONITOR",11,0xFF91A79B,true),18);

        LinearLayout hero=card();
        percent=text("--%",58,0xFF00E58A,true); percent.setGravity(Gravity.CENTER);
        status=text("Checking battery…",15,0xFFB9C9C0,false); status.setGravity(Gravity.CENTER);
        estimate=text("Time to full: unavailable",14,0xFFB9C9C0,false); estimate.setGravity(Gravity.CENTER);
        add(hero,percent,0); add(hero,status,7); add(hero,estimate,0); add(root,hero,12);

        LinearLayout metrics=card();
        power=text("-- W   Estimated input power",20,Color.WHITE,true);
        current=text("Current: unavailable",14,0xFFB9C9C0,false);
        voltage=text("Voltage: -- V",14,0xFFB9C9C0,false);
        temp=text("Temperature: -- °C",14,0xFFB9C9C0,false);
        health=text("Battery condition: unavailable",14,0xFFB9C9C0,false);
        add(metrics,power,8); add(metrics,current,6); add(metrics,voltage,6); add(metrics,temp,6); add(metrics,health,0);
        add(root,metrics,14);

        add(root,text("CHARGING CONTROLS",13,0xFF00E58A,true),8);
        LinearLayout controls=card();
        alarmToggle=new CheckBox(this); alarmToggle.setText("Alert at target charge"); alarmToggle.setTextColor(Color.WHITE); alarmToggle.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF00E58A)); alarmToggle.setChecked(true);
        targetInput=new EditText(this); targetInput.setSingleLine(true); targetInput.setInputType(2); targetInput.setText("85"); targetInput.setTextColor(Color.WHITE); targetInput.setHint("Target %");
        Button save=new Button(this); save.setText("SAVE CHARGE ALERT"); save.setTextColor(Color.BLACK); save.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF00E58A));
        notificationToggle=new CheckBox(this); notificationToggle.setText("Show charging notification"); notificationToggle.setTextColor(Color.WHITE); notificationToggle.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFF00E58A)); notificationToggle.setChecked(true);
        targetLabel=text("Target alert: 85%",12,0xFF9EB0A5,false);
        add(controls,alarmToggle,4); add(controls,targetInput,4); add(controls,save,5); add(controls,notificationToggle,4); add(controls,targetLabel,0);
        save.setOnClickListener(v -> {
            int target=85; try { target=Integer.parseInt(targetInput.getText().toString()); } catch(Exception ignored) {}
            target=Math.max(50,Math.min(100,target));
            getPreferences(0).edit().putInt("target",target).putBoolean("alarm",alarmToggle.isChecked()).putBoolean("notify",notificationToggle.isChecked()).putBoolean("alerted",false).apply();
            targetLabel.setText("Target alert saved: "+target+"%");
            Toast.makeText(this,"Charge alert saved",Toast.LENGTH_SHORT).show();
            Intent sticky=registerReceiver(null,new IntentFilter(Intent.ACTION_BATTERY_CHANGED)); if(sticky!=null) update(sticky);
        });
        alarmToggle.setChecked(getPreferences(0).getBoolean("alarm",true));
        notificationToggle.setChecked(getPreferences(0).getBoolean("notify",true));
        int saved=getPreferences(0).getInt("target",85); targetInput.setText(String.valueOf(saved)); targetLabel.setText("Target alert: "+saved+"%");
        add(root,controls,14);

        add(root,text("PERSONALIZE CHARGEX",13,0xFF00E58A,true),8);
        LinearLayout features=card();
        Button widget=featureButton("＋  Add home-screen widget");
        widget.setOnClickListener(v -> Toast.makeText(this,"Long-press your home screen → Widgets → ChargeX",Toast.LENGTH_LONG).show());
        Button overlay=featureButton("◉  Display over other apps permission");
        overlay.setOnClickListener(v -> { if(Build.VERSION.SDK_INT>=23){Intent i=new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:"+getPackageName())); startActivity(i);} });
        Button usage=featureButton("▥  Usage access settings");
        usage.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        Button aod=featureButton("☾  AOD-style battery screen");
        aod.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("AOD compatibility").setMessage("ChargeX can show a minimal screen while the app is open, but Android does not let ordinary apps replace the system Always-On Display on every phone.").setPositiveButton("OK",null).show());
        add(features,widget,5); add(features,overlay,5); add(features,usage,5); add(features,aod,0); add(root,features,14);

        add(root,text("BATTERY HEALTH",13,0xFF00E58A,true),8);
        LinearLayout note=card();
        add(note,text("Android reports battery condition (such as good, overheat or dead) on supported devices, but does not expose a trustworthy health-capacity percentage on every phone. ChargeX will not invent a percentage.",13,0xFFB9C9C0,false),0);
        add(root,note,10);
        add(root,text("Charging power is an estimate from battery current × voltage. Device readings can differ from charger output.",11,0xFF71857A,false),0);
        setContentView(scroll);
    }

    private Button featureButton(String label) {
        Button b=new Button(this); b.setText(label); b.setTextColor(Color.WHITE);
        b.setGravity(Gravity.CENTER_VERTICAL|Gravity.LEFT); b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0xFF18231D)); return b;
    }

    private void createChannel() {
        if(Build.VERSION.SDK_INT>=26) {
            NotificationChannel ch=new NotificationChannel(CHANNEL,"ChargeX charging",NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Live battery and charging information");
            ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        }
    }

    private void update(Intent i) {
        int level=i.getIntExtra(BatteryManager.EXTRA_LEVEL,-1), scale=i.getIntExtra(BatteryManager.EXTRA_SCALE,100);
        if(level<0)return;
        int pct=level*100/Math.max(1,scale);
        int st=i.getIntExtra(BatteryManager.EXTRA_STATUS,-1);
        int plug=i.getIntExtra(BatteryManager.EXTRA_PLUGGED,0);
        int mv=i.getIntExtra(BatteryManager.EXTRA_VOLTAGE,0);
        int tenth=i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE,0);
        int healthCode=i.getIntExtra(BatteryManager.EXTRA_HEALTH,-1);
        percent.setText(pct+"%");
        String state=st==BatteryManager.BATTERY_STATUS_CHARGING?"Charging":st==BatteryManager.BATTERY_STATUS_FULL?"Fully charged":"Not charging";
        status.setText(state);
        voltage.setText(String.format(Locale.US,"Voltage: %.2f V",mv/1000.0));
        temp.setText(String.format(Locale.US,"Temperature: %.1f °C",tenth/10.0));
        health.setText("Battery condition: "+healthText(healthCode));
        BatteryManager bm=(BatteryManager)getSystemService(BATTERY_SERVICE);
        int micro=bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        if(micro!=Integer.MIN_VALUE) {
            double ma=Math.abs(micro)/1000.0, watts=ma/1000.0*(mv/1000.0);
            current.setText(String.format(Locale.US,"Current: %.0f mA",ma));
            power.setText(String.format(Locale.US,"%.2f W   Estimated input power",plug==0?0:watts));
        } else { current.setText("Current: unavailable"); power.setText("Power: unavailable"); }
        int target=getPreferences(0).getInt("target",85);
        boolean alarm=getPreferences(0).getBoolean("alarm",true);
        if(alarm && plug!=0 && pct>=target) {
            targetLabel.setText("Target reached: "+target+"%");
            if(getPreferences(0).getBoolean("alerted",false)==false) {
                getPreferences(0).edit().putBoolean("alerted",true).apply();
                Toast.makeText(this,"ChargeX: target charge reached",Toast.LENGTH_LONG).show();
            }
        } else if(plug==0) getPreferences(0).edit().putBoolean("alerted",false).apply();
        if(notificationToggle!=null && notificationToggle.isChecked() && plug!=0) showNotification(pct,state);
        else ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).cancel(21);
        AppWidgetManagerHelper.refresh(this);
    }

    private String healthText(int h) {
        switch(h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return "Good";
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return "Overheating";
            case BatteryManager.BATTERY_HEALTH_DEAD: return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Over-voltage";
            case BatteryManager.BATTERY_HEALTH_COLD: return "Cold";
            case BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE: return "Unspecified failure";
            default: return "Not reported";
        }
    }

    private void showNotification(int pct,String state) {
        Notification.Builder b=Build.VERSION.SDK_INT>=26?new Notification.Builder(this,CHANNEL):new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_lock_idle_charging).setContentTitle("ChargeX · "+state)
         .setContentText(pct+"% battery · live charging monitor").setOngoing(true);
        ((NotificationManager)getSystemService(NOTIFICATION_SERVICE)).notify(21,b.build());
    }

    @Override protected void onDestroy() {
        super.onDestroy();
        if(batteryReceiver!=null) unregisterReceiver(batteryReceiver);
    }

    static class AppWidgetManagerHelper {
        static void refresh(Context c) {
            android.appwidget.AppWidgetManager m=android.appwidget.AppWidgetManager.getInstance(c);
            int[] ids=m.getAppWidgetIds(new ComponentName(c,BatteryWidget.class));
            BatteryWidget.update(c,m,ids);
        }
    }
}
