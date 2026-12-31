package com.chargex.battery;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

public class MainActivity extends Activity {
    static final int[] ACCENTS = {0xFF00E58A, 0xFF4DA3FF, 0xFFB57BFF, 0xFFFF5C8A, 0xFFFFA726, 0xFFFF5252};
    static final String[] ACCENT_NAMES = {"Green", "Blue", "Purple", "Pink", "Orange", "Red"};
    private final Handler handler = new Handler(Looper.getMainLooper());
    private LinearLayout root;
    private int page;
    static class Info {
        int pct, plug, status, mv, temp, health, ma, mah;
        String tech;
        boolean guess;
        int cycles;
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
        if (b.mv <= 0) b.mv = sysVoltage();
        if (b.mv > 0 && b.mv < 10) b.mv *= 1000;
        if (b.mv <= 0) { b.mv = 3600 + b.pct * 6; b.guess = true; }
        b.cycles = i.getIntExtra("android.os.extra.CYCLE_COUNT", 0);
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

    // Fallback for phones that report 0 V; many phones block this file
    static int sysVoltage() {
        try (java.io.BufferedReader r = new java.io.BufferedReader(
                new java.io.FileReader("/sys/class/power_supply/battery/voltage_now"))) {
            int v = Integer.parseInt(r.readLine().trim());
            return v > 100000 ? v / 1000 : v;
        } catch (Exception e) { return 0; }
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
            long seen = p.getLong("seen", 0);
            int from = p.getInt("startPct", b.pct);
            if (start != 0 && b.pct > from) {
                String old = p.getString("log", "");
                String entry = new SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(new Date(start))
                        + "  " + from + "% → " + b.pct + "% in " + duration(seen - start) + "\n";
                String[] lines = (entry + old).split("\n");
                p.edit().putString("log", TextUtils.join("\n", Arrays.copyOf(lines, Math.min(5, lines.length))) + "\n").apply();
            }
            p.edit().remove("start").remove("alerted").apply();
            return "Not charging";
        }
        if (start == 0 || now - p.getLong("seen", 0) > 120000) {
            start = now;
            p.edit().putInt("startPct", b.pct).apply();
        }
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
        // Best estimate: the speed actually measured in this session
        SharedPreferences p = prefs(c);
        int gain = b.pct - p.getInt("startPct", b.pct);
        long start = p.getLong("start", 0);
        if (start > 0 && gain >= 2)
            return "Full in about " + duration((System.currentTimeMillis() - start) / gain * (100 - b.pct));
        int cap = prefs(c).getInt("capacity", 5000);
        if (b.status != BatteryManager.BATTERY_STATUS_CHARGING || b.ma < 100) return "Time to full: calculating";
        double hours = (100 - b.pct) / 100.0 * cap / b.ma * 1.15;
        return "Full in about " + duration((long) (hours * 3600000));
    }

    private int dp(int v) { return (int) (v * getResources().getDisplayMetrics().density); }
    static final int MUTED = 0xFF8A968F;
    private Runnable live;

    private TextView text(ViewGroup to, String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s); t.setTextSize(size); t.setTextColor(color);
        t.setLineSpacing(dp(3), 1);
        to.addView(t);
        return t;
    }

    private android.graphics.drawable.GradientDrawable shape() {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(card(this)); d.setCornerRadius(dp(20));
        d.setStroke(dp(1), accent(this) & 0x00FFFFFF | 0x30000000);
        return d;
    }

    private LinearLayout panel(ViewGroup to, int width, float weight) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(14), dp(16), dp(14));
        l.setBackground(shape());
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(width, -2, weight);
        p.setMargins(dp(5), dp(5), dp(5), dp(5));
        to.addView(l, p);
        return l;
    }

    private LinearLayout box() { return panel(root, -1, 0); }

    private LinearLayout line() {
        LinearLayout l = new LinearLayout(this);
        root.addView(l);
        return l;
    }

    private void row(String icon, String title, String sub, View.OnClickListener l) {
        LinearLayout c = box();
        text(c, icon + "   " + title + "   ›", 16, ink(this));
        text(c, sub, 12, MUTED);
        c.setOnClickListener(l);
    }

    private void button(ViewGroup to, String label, View.OnClickListener l) {
        TextView t = text(to, label, 14, accent(this));
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(12), dp(8), dp(12));
        t.setOnClickListener(l);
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
        s.getThumbDrawable().setTint(accent(this));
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
        live = null;
        LinearLayout screen = new LinearLayout(this);
        screen.setOrientation(LinearLayout.VERTICAL);
        screen.setFitsSystemWindows(true);
        screen.setBackgroundColor(bg(this));
        getWindow().getDecorView().setSystemUiVisibility(light(this) ? View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : 0);
        ScrollView scroll = new ScrollView(this);
        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(11), dp(14), dp(11), dp(20));
        scroll.addView(root);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        String[] titles = {"⚡ ChargeX", "Widgets", "Alerts", "Settings", "‹  Battery Health", "‹  AOD Settings", "‹  Battery Usage"};
        TextView head = text(root, titles[p], 24, ink(this));
        head.setPadding(dp(5), 0, 0, dp(10));
        if (p > 3) head.setOnClickListener(v -> show(3));
        if (p == 0) home(); else if (p == 1) widgets(); else if (p == 2) alerts();
        else if (p == 3) more(); else if (p == 4) health(); else if (p == 5) aod(); else usage();
        LinearLayout nav = new LinearLayout(this);
        nav.setBackgroundColor(card(this));
        String[] items = {"⌂\nHome", "▦\nWidgets", "♢\nAlerts", "⋯\nMore"};
        for (int i = 0; i < 4; i++) {
            final int n = i;
            TextView t = text(nav, items[i], 13, i == Math.min(p, 3) ? accent(this) : MUTED);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, dp(8), 0, dp(8));
            t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1));
            t.setOnClickListener(v -> show(n));
        }
        screen.addView(nav);
        setContentView(screen);
        if (live != null) live.run();
    }

    @Override public void onBackPressed() {
        if (page == 0) super.onBackPressed(); else show(page > 3 ? 3 : 0);
    }

    private TextView tile(ViewGroup to, String label) {
        LinearLayout c = panel(to, 0, 1);
        text(c, label, 12, MUTED);
        return text(c, "--", 20, ink(this));
    }

    private void home() {
        final Ring ring = new Ring(this);
        root.addView(ring, new LinearLayout.LayoutParams(-1, dp(230)));
        LinearLayout full = box();
        text(full, "◷  Estimated full charge", 13, MUTED);
        final TextView eta = text(full, "", 17, ink(this));
        final ProgressBar bar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setProgressTintList(android.content.res.ColorStateList.valueOf(accent(this)));
        full.addView(bar, new LinearLayout.LayoutParams(-1, dp(14)));
        final TextView plugged = text(full, "", 12, MUTED);
        LinearLayout a = line();
        final TextView speed = tile(a, "⚡ Charging speed"), volt = tile(a, "Voltage");
        LinearLayout b = line();
        final TextView temp = tile(b, "Temperature"), health = tile(b, "♥ Battery health");
        final TextView extra = text(box(), "", 14, ink(this));
        row("↗", "Battery Usage", "Slow charging check and recent apps", v -> show(6));
        live = () -> {
            Info i = read(this);
            ring.set(i.pct, i.state());
            eta.setText(remaining(this, i));
            bar.setProgress(i.pct);
            plugged.setText(session(this, i));
            speed.setText(i.ma == 0 ? "Not reported" : String.format(Locale.US, "%s%.1f W", i.guess ? "≈ " : "", i.watts()));
            volt.setText(String.format(Locale.US, "%s%.2f V", i.guess ? "≈ " : "", i.mv / 1000.0));
            temp.setText(String.format(Locale.US, "%.1f °C", i.temp / 10.0));
            health.setText(condition(i));
            String[] plugs = {"None", "Wall charger", "USB port", "", "Wireless"};
            int gain = i.plug == 0 ? 0 : i.pct - prefs(this).getInt("startPct", i.pct);
            extra.setText("Charger: " + (i.plug < 5 ? plugs[i.plug] : "Other")
                    + "\nCurrent: " + i.ma + " mA\nGained this session: " + gain + "%"
                    + "\nCharge cycles: " + (i.cycles > 0 ? i.cycles : "not reported")
                    + (i.guess ? "\n≈ means your phone reports no voltage, so it is estimated" : "")
                    + "\n\nRecent charges\n" + prefs(this).getString("log", "None yet"));
        };
    }

    static String condition(Info b) {
        String[] h = {"Unknown", "Unknown", "Good", "Overheating", "Dead", "Over voltage", "Failure", "Cold"};
        return h[Math.max(0, Math.min(7, b.health))];
    }

    private void widgets() {
        text(root, "Tap a widget to add it to your home screen", 13, MUTED);
        String[] names = {"Circle", "Battery", "Compact", "Classic", "Graph", "Dual ring"};
        Info i = read(this);
        LinearLayout r = null;
        for (int k = 0; k < 6; k++) {
            if (k % 2 == 0) r = line();
            LinearLayout c = panel(r, 0, 1);
            ImageView img = new ImageView(this);
            img.setImageBitmap(BatteryWidget.draw(this, k, i));
            c.addView(img, new LinearLayout.LayoutParams(-1, dp(120)));
            text(c, names[k], 13, ink(this)).setGravity(Gravity.CENTER);
            final Class<?> type = BatteryWidget.TYPES[k];
            c.setOnClickListener(v -> {
                android.appwidget.AppWidgetManager m = android.appwidget.AppWidgetManager.getInstance(this);
                if (Build.VERSION.SDK_INT >= 26 && m.isRequestPinAppWidgetSupported())
                    m.requestPinAppWidget(new ComponentName(this, type), null, null);
                else Toast.makeText(this, "Long-press home screen, then Widgets", Toast.LENGTH_LONG).show();
            });
        }
    }

    private void alerts() {
        LinearLayout c = box();
        toggle(c, "Notification and background monitor", "monitor", true);
        slider(c, "Charging alarm", "target", 50, 100, 85, 1, "%");
        slider(c, "Low battery alert", "low", 5, 50, 20, 1, "%");
        slider(c, "Heat alert", "heat", 35, 50, 42, 1, " °C");
    }

    private void more() {
        text(root, "Permissions", 13, MUTED);
        row("▣", "Display over other apps", Settings.canDrawOverlays(this) ? "Allowed" : "Needed for AOD",
                v -> open(mine(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)));
        row("♢", "Notifications", "Battery alerts", v -> open(mine(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)));
        row("◔", "Usage access", "List recently used apps", v -> open(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        text(root, "Features", 13, MUTED);
        row("☾", "AOD Settings", "Customise the screen-off display", v -> show(5));
        row("♥", "Battery Health", "Condition and temperature", v -> show(4));
        row("⏻", "Battery Saver", "Open system power saving", v -> open(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)));
        row("●", "Accent colour", ACCENT_NAMES[prefs(this).getInt("accent", 0)], v -> pick("accent", ACCENT_NAMES));
        String[] bgs = {"Black", "Dark green", "Light"};
        row("◐", "Background", bgs[prefs(this).getInt("bg", 0)], v -> pick("bg", bgs));
        LinearLayout c = box();
        slider(c, "Battery capacity", "capacity", 2000, 8000, 5000, 100, " mAh");
        button(c, "Let ChargeX run in background", v -> open(mine(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)));
        text(root, "Version 5.1 · " + Build.MODEL, 12, MUTED);
    }

    private void health() {
        final Ring ring = new Ring(this);
        root.addView(ring, new LinearLayout.LayoutParams(-1, dp(230)));
        final TextView t = text(box(), "", 15, ink(this));
        live = () -> {
            Info i = read(this);
            ring.set(i.pct, condition(i));
            t.setText("Android reports: " + condition(i)
                    + (i.temp < 400 ? "\n✓ No overheating now" : "\n! Battery is hot")
                    + "\nType: " + i.tech + "\nCharge now: " + i.mah + " mAh"
                    + "\n\nAndroid does not give this app a health percentage.");
        };
    }

    private void aod() {
        LinearLayout a = box();
        toggle(a, "Open AOD when screen turns off", "aod", false);
        toggle(a, "Only while charging", "aodCharge", true);
        toggle(a, "Show date", "aodDate", true);
        toggle(a, "Show power and temperature", "aodStats", true);
        slider(a, "Clock size", "clock", 40, 90, 64, 2, "");
        slider(a, "Brightness", "bright", 1, 40, 5, 1, "%");
        button(a, "Preview AOD", v -> open(new Intent(this, Aod.class)));
    }

    private void usage() {
        LinearLayout c = box();
        final TextView tips = text(c, "", 15, ink(this));
        live = () -> tips.setText(diagnose(read(this)));
        button(c, "Display settings", v -> open(new Intent(Settings.ACTION_DISPLAY_SETTINGS)));
        button(c, "Battery usage by app", v -> open(new Intent(Intent.ACTION_POWER_USAGE_SUMMARY)));
        LinearLayout a = box();
        text(a, "Recently used apps (tap to force stop)", 15, accent(this));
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
        if (count == 0) text(a, "Allow usage access in More to see apps.", 13, MUTED);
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
            if (live != null) live.run();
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
        private String sub = "";
        Ring(Context c) { super(c); setLayerType(LAYER_TYPE_SOFTWARE, null); }
        void set(int v) { set(v, ""); }
        void set(int v, String s) { pct = v; sub = s; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() / 2f, y = getHeight() / 2f, r = Math.min(x, y) * 0.82f;
            int main = getContext() instanceof Aod ? Color.WHITE : ink(getContext()), a = accent(getContext());
            RectF box = new RectF(x - r, y - r, x + r, y + r);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(r * 0.12f); p.setStrokeCap(Paint.Cap.ROUND);
            p.setColor(0x338A968F); canvas.drawArc(box, 0, 360, false, p);
            p.setColor(a); p.setShadowLayer(r * 0.14f, 0, 0, a);
            canvas.drawArc(box, -90, 3.6f * pct, false, p);
            p.clearShadowLayer();
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setColor(main); p.setTextSize(r * 0.5f);
            canvas.drawText(pct + "%", x, y + r * 0.15f, p);
            p.setColor(a); p.setTextSize(r * 0.16f);
            canvas.drawText("⚡", x, y - r * 0.4f, p);
            canvas.drawText(sub, x, y + r * 0.48f, p);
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

    public static class Boot extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (!Intent.ACTION_BOOT_COMPLETED.equals(i.getAction()) || !prefs(c).getBoolean("monitor", true)) return;
            Intent s = new Intent(c, Monitor.class);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(s); else c.startService(s);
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
            nm.notify(1, note("live", String.format(Locale.US, "Charging power %.1f W · %d%%", b.watts(), b.pct), b.state() + " · " + remaining(this, b)));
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
            // keep the last 30 level changes for the graph widget
            String hist = prefs(this).getString("hist", "");
            if (!hist.endsWith(b.pct + ",")) {
                String[] h = (hist + b.pct + ",").split(",");
                StringBuilder out = new StringBuilder();
                for (int k = Math.max(0, h.length - 30); k < h.length; k++) out.append(h[k]).append(',');
                prefs(this).edit().putString("hist", out.toString()).apply();
            }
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
