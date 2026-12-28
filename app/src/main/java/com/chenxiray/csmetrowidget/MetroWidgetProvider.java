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
        int widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID);
        int[] live = AppWidgetManager.getInstance(context)
                .getAppWidgetIds(new ComponentName(context, MetroWidgetProvider.class));
        if (live == null || live.length == 0) {
            // 已没有存活的小组件：取消闹钟，避免空转重挂
            RefreshScheduler.cancel(context);
            return;
        }
        int[] ids = resolveTargets(widgetId, live);
        if (ids.length == 0) {
            // 请求针对的是已删除的小组件，忽略
            return;
        }
        RefreshScheduler.schedule(context);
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

    /** 把请求目标（INVALID 表示全部）与当前存活的小组件 id 求交；过期的目标返回空数组。 */
    static int[] resolveTargets(int requestedId, int[] liveIds) {
        if (liveIds == null || liveIds.length == 0) {
            return new int[0];
        }
        if (requestedId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            return liveIds;
        }
        for (int id : liveIds) {
            if (id == requestedId) {
                return new int[]{requestedId};
            }
        }
        return new int[0];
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
            if (!sameConfig(context, widgetId, cfg)) {
                return;
            }
            ConfigStore.saveSuccess(context, widgetId, r, label, now);
        } catch (Exception e) {
            if (!sameConfig(context, widgetId, cfg)) {
                return;
            }
            boolean oos = e instanceof MetroApi.ApiException && ((MetroApi.ApiException) e).outOfService;
            ConfigStore.saveError(context, widgetId, e.getMessage(), label, now, oos);
        }
        WidgetRenderer.update(context, widgetId);
    }

    private static boolean sameConfig(Context context, int widgetId, WidgetConfig before) {
        WidgetConfig cur = ConfigStore.getConfig(context, widgetId);
        return cur != null
                && eq(before.lineCode, cur.lineCode)
                && eq(before.stationCode, cur.stationCode)
                && before.direction == cur.direction;
    }

    private static boolean eq(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }

    /** 立即触发某个小组件刷新（配置保存后调用，也用于点按刷新）。 */
    public static void requestRefresh(Context context, int widgetId) {
        context.sendBroadcast(new Intent(context, MetroWidgetProvider.class)
                .setAction(ACTION_TAP)
                .putExtra(EXTRA_WIDGET_ID, widgetId));
    }
}
