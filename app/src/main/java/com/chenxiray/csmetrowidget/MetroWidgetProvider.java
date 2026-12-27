package com.chenxiray.csmetrowidget;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** 小组件广播接收器：负责定时/点按刷新与组件生命周期清理。 */
public class MetroWidgetProvider extends AppWidgetProvider {
    public static final String ACTION_REFRESH = "com.chenxiray.csmetrowidget.ACTION_REFRESH";
    public static final String ACTION_TAP = "com.chenxiray.csmetrowidget.ACTION_TAP";
    public static final String EXTRA_WIDGET_ID = "widget_id";

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        RefreshScheduler.schedule(context);
        context.sendBroadcast(new Intent(context, MetroWidgetProvider.class).setAction(ACTION_REFRESH));
    }

    @Override
    public void onEnabled(Context context) {
        RefreshScheduler.schedule(context);
    }

    @Override
    public void onDisabled(Context context) {
        RefreshScheduler.cancel(context);
    }

    @Override
    public void onDeleted(Context context, int[] appWidgetIds) {
        if (appWidgetIds != null) {
            for (int id : appWidgetIds) {
                ConfigStore.removeConfig(context, id);
            }
        }
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent == null ? null : intent.getAction();
        if (!ACTION_REFRESH.equals(action) && !ACTION_TAP.equals(action)) {
            return;
        }
        RefreshScheduler.schedule(context);
        int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        int[] ids = widgetId == AppWidgetManager.INVALID_APPWIDGET_ID
                ? AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, MetroWidgetProvider.class))
                : new int[]{widgetId};
        if (ids == null || ids.length == 0) {
            return;
        }
        final Context appCtx = context.getApplicationContext();
        final PendingResult pending = goAsync();
        final AtomicBoolean finished = new AtomicBoolean(false);
        final AtomicInteger remaining = new AtomicInteger(ids.length);
        final Runnable finishOnce = () -> {
            if (finished.compareAndSet(false, true) && pending != null) {
                pending.finish();
            }
        };
        for (final int id : ids) {
            new Thread(() -> {
                try {
                    refreshOne(appCtx, id);
                } catch (Throwable ignored) {
                    // 单个组件刷新出错不影响其他组件
                } finally {
                    if (remaining.decrementAndGet() == 0) {
                        finishOnce.run();
                    }
                }
            }, "metro-widget-refresh").start();
        }
        new Handler(Looper.getMainLooper()).postDelayed(finishOnce, 9000);
    }

    private static void refreshOne(Context context, int widgetId) {
        WidgetConfig cfg = ConfigStore.getConfig(context, widgetId);
        if (cfg == null) {
            WidgetRenderer.update(context, widgetId);
            return;
        }
        long now = System.currentTimeMillis();
        String label = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(now));
        try {
            MetroApi.PredictResult r = MetroApi.predict(cfg.stationCode, cfg.direction);
            ConfigStore.saveSuccess(context, widgetId, r, label, now);
        } catch (Exception e) {
            ConfigStore.saveError(context, widgetId, e.getMessage(), label, now);
        }
        WidgetRenderer.update(context, widgetId);
    }

    /** 立即触发某个小组件刷新（配置保存后调用，也用于点按刷新）。 */
    public static void requestRefresh(Context context, int widgetId) {
        context.sendBroadcast(new Intent(context, MetroWidgetProvider.class)
                .setAction(ACTION_TAP)
                .putExtra(EXTRA_WIDGET_ID, widgetId));
    }
}
