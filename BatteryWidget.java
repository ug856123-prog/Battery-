package com.chargex.battery;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.*;
import android.widget.RemoteViews;

public class BatteryWidget extends AppWidgetProvider {
    public static class Small extends BatteryWidget {}
    public static class Stats extends BatteryWidget {}
    public static class Classic extends BatteryWidget {}
    public static class Graph extends BatteryWidget {}
    public static class Dual extends BatteryWidget {}
    static final Class<?>[] TYPES = {BatteryWidget.class, Small.class, Stats.class, Classic.class, Graph.class, Dual.class};

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    private static void label(Canvas g, Paint p, String s, float y, float size, int color) {
        p.setStyle(Paint.Style.FILL); p.setColor(color); p.setTextSize(size);
        p.setTextAlign(Paint.Align.CENTER);
        g.drawText(s, 150, y, p);
    }

    private static void arc(Canvas g, Paint p, float r, int pct, int color) {
        RectF box = new RectF(150 - r, 150 - r, 150 + r, 150 + r);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(18); p.setStrokeCap(Paint.Cap.ROUND);
        p.setColor(0x338A968F); g.drawArc(box, 0, 360, false, p);
        p.setColor(color); g.drawArc(box, -90, 3.6f * pct, false, p);
    }

    static Bitmap draw(Context c, int kind, MainActivity.Info b) {
        Bitmap bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
        Canvas g = new Canvas(bmp);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        int a = MainActivity.accent(c), ink = MainActivity.ink(c);
        p.setColor(MainActivity.card(c));
        g.drawRoundRect(new RectF(0, 0, 300, 300), 48, 48, p);
        String pct = b.pct + "%";
        String time = MainActivity.remaining(c, b).replace("Full in ", "").replace("Time to full: ", "");
        if (kind == 0 || kind == 5) {
            arc(g, p, 112, b.pct, a);
            if (kind == 5) arc(g, p, 82, Math.min(100, b.temp / 6), 0xFF00B8A9);
            label(g, p, pct, 170, 56, ink);
        } else if (kind == 1) {
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(10); p.setColor(a);
            g.drawRoundRect(new RectF(40, 90, 245, 210), 24, 24, p);
            p.setStyle(Paint.Style.FILL);
            g.drawRect(250, 128, 265, 172, p);
            p.setAlpha(120);
            g.drawRoundRect(new RectF(54, 104, 54 + 177 * b.pct / 100f, 196), 14, 14, p);
            label(g, p, pct, 170, 54, ink);
        } else if (kind == 4) {
            String[] h = c.getSharedPreferences("cx", 0).getString("hist", "").split(",");
            Path path = new Path();
            for (int i = 0; i < h.length; i++) {
                if (h[i].isEmpty()) continue;
                float x = 30 + i * 240f / Math.max(1, h.length - 1), y = 180 - Integer.parseInt(h[i]) * 1.4f;
                if (path.isEmpty()) path.moveTo(x, y); else path.lineTo(x, y);
            }
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(8); p.setColor(a);
            g.drawPath(path, p);
            label(g, p, pct, 250, 54, ink);
        } else {
            label(g, p, (kind == 2 ? "⚡ " : "▮ ") + pct, 140, 66, ink);
            label(g, p, kind == 2 ? b.state() : "◷ " + time, 205, time.length() > 14 ? 26 : 34, a);
        }
        return bmp;
    }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        MainActivity.Info b = MainActivity.read(c);
        for (int k = 0; k < TYPES.length; k++) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, TYPES[k]));
            if (ids.length == 0) continue;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_battery);
            v.setImageViewBitmap(R.id.widget_image, draw(c, k, b));
            v.setOnClickPendingIntent(R.id.widget_image, PendingIntent.getActivity(c, 0,
                    new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
            for (int id : ids) m.updateAppWidget(id, v);
        }
    }
}
