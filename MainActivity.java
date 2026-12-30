package com.chargex.battery;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int[] ACCENTS = {0xFF00E58A, 0xFF4DA3FF, 0xFFB57BFF, 0xFFFF5C8A, 0xFFFFA726, 0xFFFF5252};
    static final String[] ACCENT_NAMES = {"Green", "Blue", "Purple", "Pink", "Orange", "Red"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Ring ring;
    private TextView status, times, details, tips;
    private LinearLayout root;
    private int page;
    static class Info {
        int pct, plug, status, mv, temp, health, ma, mah;
        String tech;
        double watts() { return ma / 1000.0 * mv / 1000.0; }
        String state() {
            if (status == BatteryManager.BATTERY_STATUS_FULL) return "Fully charged";
            if (status == BatteryManager.BATTERY_STATUS_CHARGING) return "Charging";
            return plug != 0 ? "Plugged in" : "On battery";
        }
    }

    static Info read(Context c) {
        Intent i = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        Info b = new Info();
        if (i == null) return b;
        b.pct = i.getIntExtra("level", 0) * 100 / Math.max(1, i.getIntExtra("scale", 100));
        b.plug = i.getIntExtra("plugged", 0);
        b.status = i.getIntExtra("status", 1);
        b.mv = i.getIntExtra("voltage", 0);
        b.temp = i.getIntExtra("temperature", 0);
        b.health = i.getIntExtra("health", 1);
        b.tech = i.getStringExtra("technology");
        BatteryManager m = (BatteryManager) c.getSystemService(BATTERY_SERVICE);
        int raw = m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
        long a = raw == Integer.MIN_VALUE ? 0 : Math.abs((long) raw);
        b.ma = (int) (a < 10000 ? a : a / 1000);
        int charge = m.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
        b.mah = charge > 0 ? charge / 1000 : 0;
        return b;
    }

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences("cx", 0); }

    static String duration(long ms) {
        long m = ms / 60000;
        return m < 60 ? m + " min" : (m / 60) + " h " + (m % 60) + " min";
    }

    // Remembers when this charging session was first seen; returns its text
    static String session(Context c, Info b) {
        SharedPreferences p = prefs(c);
        long now = System.currentTimeMillis(), start = p.getLong("start", 0);
        if (b.plug == 0) {
            p.edit().remove("start").remove("alerted").apply();
            return "Not charging";
        }
        if (start == 0 || now - p.getLong("seen", 0) > 120000) start = now;
        p.edit().putLong("start", start).putLong("seen", now).apply();
        return "Plugged in for " + duration(now - start);
    }

    static int accent(Context c) { return ACCENTS[prefs(c).getInt("accent", 0)]; }
    static boolean light(Context c) { return prefs(c).getInt("bg", 0) == 2; }
    static int bg(Context c) { return new int[]{0xFF000000, 0xFF0B1210, 0xFFF2F5F3}[prefs(c).getInt("bg", 0)]; }
    static int card(Context c) { return new int[]{0xFF101412, 0xFF17221D, 0xFFFFFFFF}[prefs(c).getInt("bg", 0)]; }
    static int ink(Context c) { return light(c) ? 0xFF111614 : Color.WHITE; }

    static String remaining(Context c, Info b) {
        if (b.plug == 0) return "Not charging";
        if (b.pct >= 100) return "Full";
        if (Build.VERSION.SDK_INT >= 28) {
            long ms = ((BatteryManager) c.getSystemService(BATTERY_SERVICE)).computeChargeTimeRemaining();
            if (ms >= 60000) return "Full in " + duration(ms);
        }
        // Many phones report 0, so estimate from current and capacity
        int cap = prefs(c).getInt("capacity", 5000);
        if (b.status != BatteryManager.BATTERY_STATUS_CHARGING || b.ma < 100) return "Time to full: calculating";
        double hours = (100 - b.pct) / 100.0 * cap / b.ma * 1.3;
        return "Full in about " + duration((long) (hours * 3600000));
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }

    private TextView text(ViewGroup to, String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(4), 1);
        to.addView(t);
        return t;
    }

    private LinearLayout box() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(18), dp(16), dp(18), dp(16));
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(card(this)); d.setCornerRadius(dp(22));
        l.setBackground(d);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(12);
        root.addView(l, p);
        return l;
    }

    private Button button(ViewGroup to, String label, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(label); b.setAllCaps(false); b.setOnClickListener(l);
        b.setTextColor(ink(this));
        b.getBackground().setTint(light(this) ? 0xFFE3E9E5 : 0xFF2A332E);
        to.addView(b);
        return b;
    }

    private void open(Intent i) {
        try { startActivity(i); }
        catch (Exception e) { Toast.makeText(this, "Not available on this phone", Toast.LENGTH_SHORT).show(); }
    }

    private Intent mine(String action) {
        return new Intent(action, android.net.Uri.parse("package:" + getPackageName()));
    }

    private void toggle(ViewGroup to, String label, String key, boolean def) {
        Switch s = new Switch(this);
        s.setText(label); s.setTextColor(ink(this));
        s.setPadding(0, dp(8), 0, dp(8));
        s.setChecked(prefs(this).getBoolean(key, def));
        s.setOnCheckedChangeListener((v, on) -> {
            prefs(this).edit().putBoolean(key, on).apply();
            if (key.equals("monitor")) service(on);
        });
        to.addView(s);
    }

    private void slider(ViewGroup to, String label, String key, int min, int max, int def, int step, String unit) {
        TextView t = text(to, "", 15, ink(this));
        SeekBar bar = new SeekBar(this);
        bar.setMax((max - min) / step);
        int now = prefs(this).getInt(key, def);
        bar.setProgress((now - min) / step);
        t.setText(label + ": " + now + unit);
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean user) {
                t.setText(label + ": " + (min + v * step) + unit);
                prefs(MainActivity.this).edit().putInt(key, min + v * step).remove("alerted").apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        to.addView(bar);
    }

    private void show(int p) {
        page = p;
        ring = null; status = null; details = null; tips = null;
        ScrollView scroll = new ScrollView(this);
        scroll.setFitsSystemWindows(true);
        scroll.setBackgroundColor(bg(this));
        getWindow().getDecorView().setSystemUiVisibility(light(this) ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(16), dp(16), dp(24));
        scroll.addView(root);
        text(root, "ChargeX", 28, accent(this));
        text(root, "Version 4.0 · " + Build.MODEL + " · Android " + Build.VERSION.RELEASE, 12, 0xFF8A968F);
        LinearLayout tabs = new LinearLayout(this);
        root.addView(tabs);
        String[] names = {"Home", "Doctor", "Settings"};
        for (int i = 0; i < 3; i++) {
            final int n = i;
            Button b = button(tabs, names[i], v -> show(n));
            b.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            if (i == page) b.setTextColor(accent(this));
        }
        if (page == 0) home(); else if (page == 1) doctor(); else settings();
        setContentView(scroll);
    }

    private void home() {
        LinearLayout hero = box();
        ring = new Ring(this);
        hero.addView(ring, new LinearLayout.LayoutParams(-1, dp(210)));
        status = text(hero, "", 18, ink(this));
        status.setGravity(Gravity.CENTER);
        times = text(hero, "", 14, 0xFF8A968F);
        times.setGravity(Gravity.CENTER);
        details = text(box(), "", 15, ink(this));
        LinearLayout tools = box();
        button(tools, "Preview AOD", v -> open(new Intent(this, Aod.class)));
        widget(tools, "Add battery widget", BatteryWidget.class);
        widget(tools, "Add small widget", BatteryWidget.Small.class);
        widget(tools, "Add power widget", BatteryWidget.Stats.class);
    }

    private void widget(ViewGroup to, String label, Class<?> type) {
        button(to, label, v -> {
            android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
            if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported())
                m.requestPinAppWidget(new ComponentName(this, type), null, null);
            else Toast.makeText(this, "Long-press home screen, then Widgets", Toast.LENGTH_LONG).show();
        });
    }

    private void doctor() {
        LinearLayout c = box();
        text(c, "Slow charging check", 18, accent(this));
        tips = text(c, "", 15, ink(this));
        button(c, "Display settings (lower brightness)", v -> open(new Intent(Settings.ACTION_DISPLAY_SETTINGS)));
        button(c, "Battery usage by app", v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
        LinearLayout a = box();
        text(a, "Recently used apps", 18, accent(this));
        text(a, "These may still be running. Tap one, then Force stop. This list does not prove they drain power.", 13, 0xFF8A968F);
        android.app.usage.UsageStatsManager m = (android.app.usage.UsageStatsManager) getSystemService(USAGE_STATS_SERVICE);
        long now = System.currentTimeMillis();
        int count = 0;
        HashSet<String> seen = new HashSet<>();
        List<android.app.usage.UsageStats> list = m.queryUsageStats(
                android.app.usage.UsageStatsManager.INTERVAL_DAILY, now - 86400000, now);
        Collections.sort(list, (x, y) -> Long.compare(y.getLastTimeUsed(), x.getLastTimeUsed()));
        for (android.app.usage.UsageStats u : list) {
            String pkg = u.getPackageName();
            if (count == 6 || now - u.getLastTimeUsed() > 3600000) break;
            if (pkg.equals(getPackageName()) || !seen.add(pkg)
                    || getPackageManager().getLaunchIntentForPackage(pkg) == null) continue;
            try {
                String name = getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0)).toString();
                button(a, name, v -> open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:" + pkg))));
                count++;
            } catch (Exception ignored) {}
        }
        if (count == 0) button(a, "Allow usage access to see apps", v -> open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
    }

    private String diagnose(Info b) {
        if (b.plug == 0) return "Plug in the charger to run the check.";
        String s = String.format(Locale.US, "Now %.1f W\n", b.watts());
        boolean slow = b.watts() < 7;
        if (b.plug == BatteryManager.BATTERY_PLUGGED_USB) s += "• USB port charging is slow. Use a wall charger.\n";
        if (b.plug == BatteryManager.BATTERY_PLUGGED_WIRELESS) s += "• Wireless is often slower than a cable.\n";
        if (b.temp >= 390) s += "• Phone is warm. Remove the case and stop games or camera.\n";
        if (b.pct >= 80) s += "• Slowing above 80% is normal.\n";
        else if (slow) s += "• Low power. Try another cable and charger, and turn the screen off.\n";
        else s += "• Charging power looks reasonable.\n";
        return s;
    }

    private void settings() {
        LinearLayout t = box();
        text(t, "Theme", 18, accent(this));
        button(t, "Accent: " + ACCENT_NAMES[prefs(this).getInt("accent", 0)], v -> pick("accent", ACCENT_NAMES));
        button(t, "Background: " + new String[]{"Black", "Dark green", "Light"}[prefs(this).getInt("bg", 0)],
                v -> pick("bg", new String[]{"Black", "Dark green", "Light"}));
        LinearLayout a = box();
        text(a, "Screen-off AOD", 18, accent(this));
        toggle(a, "Open AOD when screen turns off", "aod", false);
        toggle(a, "Only while charging", "aodCharge", true);
        toggle(a, "Show date", "aodDate", true);
        toggle(a, "Show power and temperature", "aodStats", true);
        slider(a, "Clock size", "clock", 40, 90, 64, 2, "");
        slider(a, "Brightness", "bright", 1, 40, 5, 1, "%");
        button(a, "Allow display over other apps (required)", v -> open(mine(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)));
        LinearLayout m = box();
        text(m, "Alerts and battery", 18, accent(this));
        toggle(m, "Background monitor", "monitor", true);
        slider(m, "Charge alert", "target", 50, 100, 85, 1, "%");
        slider(m, "Low battery alert", "low", 5, 50, 20, 1, "%");
        slider(m, "Heat alert", "heat", 35, 50, 42, 1, " °C");
        slider(m, "Battery capacity", "capacity", 2000, 8000, 5000, 100, " mAh");
        button(m, "App permissions and auto-launch", v -> open(mine(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)));
        button(m, "Battery optimisation", v -> open(new Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)));
    }

    private void pick(String key, String[] names) {
        new AlertDialog.Builder(this).setItems(names, (d, i) -> {
            prefs(this).edit().putInt(key, i).apply();
            BatteryWidget.updateAll(this);
            show(page);
        }).show();
    }

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 1);
    }

    private void service(boolean on) {
        Intent i = new Intent(this, Monitor.class);
        if (!on) stopService(i);
        else if (Build.VERSION.SDK_INT >= 26) startForegroundService(i);
        else startService(i);
    }

    private final Runnable tick = new Runnable() {
        public void run() {
            Context c = MainActivity.this;
            Info b = read(c);
            String time = session(c, b);
            if (page == 0) {
                ring.set(b.pct);
                status.setText(b.state());
                times.setText(time + "\n" + remaining(c, b));
                String[] health = {"Unknown", "Unknown", "Good", "Overheating", "Dead", "Over voltage", "Failure", "Cold"};
                details.setText(String.format(Locale.US,
                        "Power  %.1f W\nCurrent  %d mA\nVoltage  %.2f V\nTemperature  %.1f °C\nHealth  %s\nType  %s\nCharge now  %s",
                        b.watts(), b.ma, b.mv / 1000.0, b.temp / 10.0,
                        health[Math.max(0, Math.min(7, b.health))], b.tech, b.mah > 0 ? b.mah + " mAh" : "--"));
            } else if (page == 1) tips.setText(diagnose(b));
            handler.postDelayed(this, 2000);
        }
    };

    @Override protected void onResume() {
        super.onResume();
        if (prefs(this).getBoolean("monitor", true)) service(true);
        show(page);
        handler.post(tick);
    }
    @Override protected void onPause() { super.onPause(); handler.removeCallbacks(tick); }

    static class Ring extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int pct;
        Ring(Context c) { super(c); }
        void set(int v) { pct = v; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.85f;
            RectF box = new RectF(x - r, y - r, x + r, y + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.11f); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x338A968F); canvas.drawArc(box, 0, 360, false, p);
            p.setColor(accent(getContext())); canvas.drawArc(box, -90, 3.6f * pct, false, p);
            p.setStyle(Paint.Style.FILL); p.setColor(getContext() instanceof Aod ? Color.WHITE : ink(getContext()));
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(r * 0.5f);
            canvas.drawText(pct + "%", x, y + r * 0.17f, p);
        }
    }

    public static class Aod extends Activity {
        static boolean showing;
        private final Handler h = new Handler(Looper.getMainLooper());
        private LinearLayout col;
        private TextView clock, info;
        private Ring ring;
        private long lastTap;
        private final Runnable tick = new Runnable() {
            public void run() {
                Info b = read(Aod.this);
                Date now = new Date();
                SharedPreferences p = prefs(Aod.this);
                clock.setText(new SimpleDateFormat("HH:mm", Locale.getDefault()).format(now));
                String s = p.getBoolean("aodDate", true)
                        ? new SimpleDateFormat("EEE, d MMM", Locale.getDefault()).format(now) + "\n" : "";
                s += b.state() + "\n" + remaining(Aod.this, b);
                if (p.getBoolean("aodStats", true))
                    s += String.format(Locale.US, "\n%.1f W · %.1f °C", b.watts(), b.temp / 10.0);
                info.setText(s);
                ring.set(b.pct);
                long m = System.currentTimeMillis() / 60000;
                col.setTranslationX((m % 7 - 3) * 8);
                col.setTranslationY((m % 11 - 5) * 14);
                h.postDelayed(this, 5000);
            }
        };
        @Override public void onCreate(Bundle b) {
            super.onCreate(b);
            showing = true;
            listen();
            if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true); }
            else getWindow().addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON);
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.screenBrightness = prefs(this).getInt("bright", 5) / 100f;
            getWindow().setAttributes(lp);
            col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            clock = new TextView(this);
            clock.setTextSize(prefs(this).getInt("clock", 64));
            clock.setTextColor(accent(this)); clock.setGravity(Gravity.CENTER);
            ring = new Ring(this) ;
            info = new TextView(this);
            info.setTextSize(18); info.setTextColor(0xFFB0B8B4); info.setGravity(Gravity.CENTER);
            int size = (int) (180 * getResources().getDisplayMetrics().density);
            col.addView(clock);
            col.addView(ring, new LinearLayout.LayoutParams(size, size));
            col.addView(info);
            FrameLayout f = new FrameLayout(this);
            f.setBackgroundColor(Color.BLACK);
            f.addView(col, new FrameLayout.LayoutParams(-1, -1));
            f.setOnClickListener(v -> {
                if (System.currentTimeMillis() - lastTap < 400) finish();
                lastTap = System.currentTimeMillis();
            });
            setContentView(f);
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
        @Override protected void onResume() { super.onResume(); h.post(tick); }
        @Override protected void onPause() { super.onPause(); h.removeCallbacks(tick); }
        @Override protected void onDestroy() { super.onDestroy(); showing = false; unregisterReceiver(closer); }
        static void close(Context c) { c.sendBroadcast(new Intent("cx.close").setPackage(c.getPackageName())); }
        private final BroadcastReceiver closer = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) { finish(); }
        };
        private void listen() {
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(closer, new IntentFilter("cx.close"), Context.RECEIVER_NOT_EXPORTED);
            else registerReceiver(closer, new IntentFilter("cx.close"));
        }
    }

    public static class Monitor extends Service {
        private final Handler h = new Handler(Looper.getMainLooper());
        private NotificationManager nm;
        private final Runnable tick = new Runnable() {
            public void run() { refresh(); h.postDelayed(this, 30000); }
        };
        private final BroadcastReceiver receiver = new BroadcastReceiver() {
            public void onReceive(Context c, Intent i) {
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) screenOff();
                else refresh();
            }
        };

        private void screenOff() {
            // Power button pressed while AOD is up: close it and leave the screen off
            if (Aod.showing) { Aod.close(this); Aod.showing = false; return; }
            SharedPreferences p = prefs(this);
            if (!p.getBoolean("aod", false) || !Settings.canDrawOverlays(this)) return;
            if (p.getBoolean("aodCharge", true) && read(this).plug == 0) return;
            h.postDelayed(() -> startActivity(new Intent(this, Aod.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)), 700);
        }

        private Notification note(String channel, String title, String body) {
            Notification.Builder n = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(this, channel) : new Notification.Builder(this);
            if (Build.VERSION.SDK_INT < 26 && channel.equals("alert")) n.setDefaults(Notification.DEFAULT_ALL);
            return n.setSmallIcon(android.R.drawable.ic_lock_idle_charging)
                    .setContentTitle(title).setContentText(body)
                    .setContentIntent(PendingIntent.getActivity(this, 0,
                            new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE))
                    .build();
        }

        private void refresh() {
            Info b = read(this);
            String s = session(this, b);
            nm.notify(1, note("live", b.pct + "% · " + b.state(), s));
            int target = prefs(this).getInt("target", 85);
            if (b.plug != 0 && b.pct >= target && !prefs(this).getBoolean("alerted", false)) {
                prefs(this).edit().putBoolean("alerted", true).apply();
                nm.notify(2, note("alert", "Battery at " + b.pct + "%", "You can unplug your charger"));
            }
            boolean hot = b.temp >= prefs(this).getInt("heat", 42) * 10;
            if (hot && !prefs(this).getBoolean("hot", false))
                nm.notify(3, note("alert", "Phone is hot", "Unplug or close heavy apps"));
            prefs(this).edit().putBoolean("hot", hot).apply();
            boolean low = b.plug == 0 && b.pct <= prefs(this).getInt("low", 20);
            if (low && !prefs(this).getBoolean("wasLow", false))
                nm.notify(4, note("alert", "Battery low: " + b.pct + "%", "Plug in soon"));
            prefs(this).edit().putBoolean("wasLow", low).apply();
            BatteryWidget.updateAll(this);
        }

        @Override public void onCreate() {
            nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel("live", "Live battery", NotificationManager.IMPORTANCE_LOW));
                nm.createNotificationChannel(new NotificationChannel("alert", "Charge alert", NotificationManager.IMPORTANCE_HIGH));
            }
            startForeground(1, note("live", "ChargeX", "Monitoring battery"));
            IntentFilter f = new IntentFilter(Intent.ACTION_BATTERY_CHANGED);
            f.addAction(Intent.ACTION_SCREEN_OFF);
            registerReceiver(receiver, f);
            h.post(tick);
        }
        @Override public int onStartCommand(Intent i, int flags, int id) { return START_STICKY; }
        @Override public IBinder onBind(Intent i) { return null; }
        @Override public void onDestroy() { h.removeCallbacks(tick); unregisterReceiver(receiver); }
    }
}
