package com.chenxiray.csmetrowidget;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

/** 接收 PackageInstaller 的安装结果并轻提示。 */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent == null ? PackageInstaller.STATUS_FAILURE
                : intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_SUCCESS) {
            toast(context, "更新已安装");
        } else {
            String msg = intent == null ? null : intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            toast(context, "安装未完成" + (msg == null || msg.isEmpty() ? "" : "：" + msg));
        }
    }

    static void toast(Context ctx, String text) {
        Handler main = new Handler(Looper.getMainLooper());
        main.post(() -> Toast.makeText(ctx.getApplicationContext(), text, Toast.LENGTH_SHORT).show());
    }
}
