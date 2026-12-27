package com.chenxiray.csmetrowidget;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.SystemClock;

/** 约 60s 一次的非精确重复闹钟，触发全部小组件刷新。 */
public final class RefreshScheduler {
    public static final long INTERVAL_MS = 60_000L;
    private static final int REQUEST_CODE = 1001;

    private RefreshScheduler() {
    }

    static PendingIntent alarmIntent(Context ctx) {
        Intent i = new Intent(ctx, MetroWidgetProvider.class)
                .setAction(MetroWidgetProvider.ACTION_REFRESH)
                .setData(Uri.parse("csmetrowidget://alarm"));
        return PendingIntent.getBroadcast(ctx, REQUEST_CODE, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    public static void schedule(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        am.setInexactRepeating(AlarmManager.ELAPSED_REALTIME,
                SystemClock.elapsedRealtime() + INTERVAL_MS, INTERVAL_MS, alarmIntent(ctx));
    }

    public static void cancel(Context ctx) {
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) {
            return;
        }
        am.cancel(alarmIntent(ctx));
    }
}
