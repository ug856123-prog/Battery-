package com.chargex.battery;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.BatteryManager;
import android.widget.RemoteViews;

public class BatteryWidget extends AppWidgetProvider {
    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        update(context, manager, ids);
    }

    static void update(Context context, AppWidgetManager manager, int[] ids) {
        Intent battery = context.registerReceiver(null, new android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = battery == null ? -1 : battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = battery == null ? 100 : battery.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        int pct = level < 0 ? -1 : level * 100 / Math.max(1, scale);
        int status = battery == null ? -1 : battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        String label = status == BatteryManager.BATTERY_STATUS_CHARGING ? "Charging" :
                status == BatteryManager.BATTERY_STATUS_FULL ? "Full" : "Not charging";
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_battery);
        views.setTextViewText(R.id.widget_percent, pct < 0 ? "--%" : pct + "%");
        views.setTextViewText(R.id.widget_status, label);
        for (int id : ids) manager.updateAppWidget(id, views);
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (Intent.ACTION_BATTERY_CHANGED.equals(intent.getAction())) {
            AppWidgetManager manager = AppWidgetManager.getInstance(context);
            update(context, manager, manager.getAppWidgetIds(new ComponentName(context, BatteryWidget.class)));
        }
    }
}
