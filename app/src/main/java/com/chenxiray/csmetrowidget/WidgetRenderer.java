package com.chenxiray.csmetrowidget;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.util.TypedValue;
import android.view.View;
import android.widget.RemoteViews;

/** 把 WidgetText 的视图模型渲染到 RemoteViews。 */
public final class WidgetRenderer {
    private WidgetRenderer() {
    }

    public static void update(Context context, int widgetId) {
        WidgetConfig cfg = ConfigStore.getConfig(context, widgetId);
        StoredResult r = ConfigStore.getResult(context, widgetId);
        WidgetText.Vm vm = WidgetText.build(cfg, r);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_metro);

        if (!vm.configured) {
            views.setInt(R.id.w_band, "setBackgroundResource", R.drawable.band_01);
            views.setTextViewText(R.id.w_line_badge, "");
            views.setTextViewText(R.id.w_station_name, vm.station);
            views.setTextViewText(R.id.w_direction, "");
            views.setTextViewText(R.id.w_t1, "—");
            views.setTextViewText(R.id.w_t2, "—");
            views.setTextViewText(R.id.w_first, "");
            views.setTextViewText(R.id.w_last, "");
            views.setTextViewText(R.id.w_updated, "");
            views.setTextViewText(R.id.w_refresh_hint, "");
            views.setTextViewText(R.id.w_tips, "");
            views.setViewVisibility(R.id.w_label1, View.VISIBLE);
            views.setViewVisibility(R.id.w_label2, View.VISIBLE);
            views.setViewVisibility(R.id.w_t2_box, View.VISIBLE);
            views.setViewVisibility(R.id.w_t2, View.VISIBLE);
            views.setTextViewTextSize(R.id.w_t1, TypedValue.COMPLEX_UNIT_SP, 28f);
            views.setTextColor(R.id.w_station_name, 0xFFFFFFFF);
            views.setOnClickPendingIntent(R.id.widget_root, configurePendingIntent(context, widgetId));
        } else {
            views.setInt(R.id.w_band, "setBackgroundResource", LineStyle.bandDrawable(cfg.lineCode));
            views.setTextViewText(R.id.w_line_badge, vm.badge);
            views.setTextViewText(R.id.w_station_name, vm.station);
            views.setTextViewText(R.id.w_direction, vm.direction);
            views.setTextColor(R.id.w_line_badge, vm.textColor);
            views.setTextColor(R.id.w_station_name, vm.textColor);
            views.setTextColor(R.id.w_direction, vm.textColor);
            views.setTextViewText(R.id.w_t1, vm.t1);
            views.setTextViewText(R.id.w_t2, vm.t2);
            if (vm.outOfService) {
                views.setViewVisibility(R.id.w_label1, View.GONE);
                views.setViewVisibility(R.id.w_label2, View.GONE);
                views.setViewVisibility(R.id.w_t2_box, View.GONE);
                views.setViewVisibility(R.id.w_t2, View.GONE);
                views.setTextViewTextSize(R.id.w_t1, TypedValue.COMPLEX_UNIT_SP, 15f);
            } else {
                views.setViewVisibility(R.id.w_label1, View.VISIBLE);
                views.setViewVisibility(R.id.w_label2, View.VISIBLE);
                views.setViewVisibility(R.id.w_t2_box, View.VISIBLE);
                views.setViewVisibility(R.id.w_t2, View.VISIBLE);
                views.setTextViewTextSize(R.id.w_t1, TypedValue.COMPLEX_UNIT_SP, 28f);
            }
            views.setTextViewText(R.id.w_first, vm.first);
            views.setTextViewText(R.id.w_last, vm.last);
            views.setTextViewText(R.id.w_updated, vm.updated);
            views.setTextViewText(R.id.w_refresh_hint, vm.refreshHint);
            views.setTextViewText(R.id.w_tips, vm.tips);
            views.setOnClickPendingIntent(R.id.widget_root, refreshPendingIntent(context, widgetId));
        }
        AppWidgetManager.getInstance(context).updateAppWidget(widgetId, views);
    }

    private static PendingIntent refreshPendingIntent(Context context, int widgetId) {
        Intent i = new Intent(context, MetroWidgetProvider.class)
                .setAction(MetroWidgetProvider.ACTION_TAP)
                .setData(Uri.parse("csmetrowidget://tap/" + widgetId))
                .putExtra(MetroWidgetProvider.EXTRA_WIDGET_ID, widgetId);
        return PendingIntent.getBroadcast(context, 2000 + widgetId, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static PendingIntent configurePendingIntent(Context context, int widgetId) {
        Intent i = new Intent(context, MainActivity.class)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, 3000 + widgetId, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
