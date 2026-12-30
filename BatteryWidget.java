package com.chargex.battery;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;
import java.util.Locale;

public class BatteryWidget extends AppWidgetProvider {
    public static class Small extends BatteryWidget {}
    public static class Stats extends BatteryWidget {}

    @Override public void onUpdate(Context c, AppWidgetManager m, int[] ids) { updateAll(c); }

    static void updateAll(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        MainActivity.Info b = MainActivity.read(c);
        Class<?>[] types = {BatteryWidget.class, Small.class, Stats.class};
        for (int k = 0; k < types.length; k++) {
            int[] ids = m.getAppWidgetIds(new ComponentName(c, types[k]));
            if (ids.length == 0) continue;
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_battery);
            v.setTextViewText(R.id.widget_percent, k == 2
                    ? String.format(Locale.US, "%.1f W", b.watts()) : b.pct + "%");
            v.setTextViewTextSize(R.id.widget_percent, TypedValue.COMPLEX_UNIT_SP, k == 1 ? 40 : 30);
            v.setTextViewText(R.id.widget_status, k == 2
                    ? b.pct + "% · " + (b.temp / 10) + "°C\n" + MainActivity.remaining(c, b)
                    : b.state() + " · " + (b.temp / 10) + "°C");
            v.setViewVisibility(R.id.widget_status, k == 1 ? View.GONE : View.VISIBLE);
            v.setViewVisibility(R.id.widget_bar, k == 2 ? View.GONE : View.VISIBLE);
            v.setProgressBar(R.id.widget_bar, 100, b.pct, false);
            v.setInt(R.id.widget_root, "setBackgroundColor", MainActivity.card(c));
            v.setTextColor(R.id.widget_percent, MainActivity.ink(c));
            v.setTextColor(R.id.widget_status, MainActivity.accent(c));
            if (Build.VERSION.SDK_INT >= 31)
                v.setColorStateList(R.id.widget_bar, "setProgressTintList",
                        ColorStateList.valueOf(MainActivity.accent(c)));
            v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(c, 0,
                    new Intent(c, MainActivity.class), PendingIntent.FLAG_IMMUTABLE));
            for (int id : ids) m.updateAppWidget(id, v);
        }
    }
}
