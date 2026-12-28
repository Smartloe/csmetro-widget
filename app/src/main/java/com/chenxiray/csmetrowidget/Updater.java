package com.chenxiray.csmetrowidget;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.function.Consumer;

/** 从 GitHub Release 检查、下载并安装新版 APK。 */
public final class Updater {
    public static final String GITHUB_REPO = "Smartloe/csmetro-widget";
    public static final String LATEST_RELEASE_URL =
            "https://github.com/" + GITHUB_REPO + "/releases/latest";
    private static final int TIMEOUT_MS = 5000;
    private static final String TAG = "Updater";

    private Updater() {
    }

    public static final class ReleaseInfo {
        public int versionCode;
        public String versionName;
        public String apkUrl;
    }

    /** 检查更新的三态结果：update 非空=有新版；failed=true=检查失败；否则=已是最新。 */
    public static final class CheckResult {
        public final ReleaseInfo update;
        public final boolean failed;

        public CheckResult(ReleaseInfo update, boolean failed) {
            this.update = update;
            this.failed = failed;
        }
    }

    static String serialize(ReleaseInfo info) {
        if (info == null) {
            return "none";
        }
        return info.versionCode + "|" + info.versionName + "|" + info.apkUrl;
    }

    static ReleaseInfo deserialize(String saved) {
        if (saved == null || saved.isEmpty() || "none".equals(saved)) {
            return null;
        }
        String[] parts = saved.split("\\|", 3);
        if (parts.length != 3 || parts[1].isEmpty()
                || !parts[2].startsWith("https://github.com/" + GITHUB_REPO + "/")) {
            return null;
        }
        try {
            ReleaseInfo info = new ReleaseInfo();
            info.versionCode = Integer.parseInt(parts[0]);
            info.versionName = parts[1];
            info.apkUrl = parts[2];
            return info;
        } catch (RuntimeException e) {
            return null;
        }
    }

    /**
     * 解析 releases/latest 的 302 Location（形如 .../releases/tag/v1.0.12）。
     * 不走 GitHub API，避免共享 IP 下未认证请求 60 次/小时的限流。
     */
    public static ReleaseInfo parseLatestLocation(String location) {
        if (location == null) {
            return null;
        }
        int idx = location.lastIndexOf("/releases/tag/");
        if (idx < 0) {
            return null;
        }
        String tag = location.substring(idx + "/releases/tag/".length());
        int cut = tag.indexOf('?');
        if (cut >= 0) {
            tag = tag.substring(0, cut);
        }
        if (!tag.matches("v1\\.0\\.\\d+")) {
            return null;
        }
        String versionName = tag.substring(1);
        int run = Integer.parseInt(versionName.substring("1.0.".length()));
        ReleaseInfo info = new ReleaseInfo();
        info.versionCode = 1000 + run;
        info.versionName = versionName;
        info.apkUrl = "https://github.com/" + GITHUB_REPO + "/releases/download/" + tag
                + "/csmetro-widget-" + tag + ".apk";
        return info;
    }

    public static int installedVersionCode(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                return (int) pi.getLongVersionCode();
            }
            return pi.versionCode;
        } catch (PackageManager.NameNotFoundException e) {
            return 0;
        }
    }

    public static String installedVersionName(Context ctx) {
        try {
            PackageInfo pi = ctx.getPackageManager().getPackageInfo(ctx.getPackageName(), 0);
            return pi.versionName == null ? "" : pi.versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    /**
     * 后台检查最新 Release，在主线程回调三态结果。
     */
    public static void checkAsync(Context ctx, Consumer<CheckResult> cb) {
        final Context appCtx = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            ReleaseInfo result = null;
            boolean failed = false;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setInstanceFollowRedirects(false);
                conn.setRequestProperty("User-Agent", "csmetro-widget");
                int code = conn.getResponseCode();
                if (code >= 300 && code < 400) {
                    ReleaseInfo latest = parseLatestLocation(conn.getHeaderField("Location"));
                    if (latest == null) {
                        failed = true;
                        Log.w(TAG, "unexpected release location");
                    } else if (latest.versionCode > installedVersionCode(appCtx)) {
                        result = latest;
                    }
                } else {
                    failed = true;
                    Log.w(TAG, "update check http " + code);
                }
            } catch (Exception e) {
                failed = true;
                Log.w(TAG, "update check failed", e);
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            final CheckResult out = new CheckResult(result, failed);
            main.post(() -> cb.accept(out));
        }, "metro-update-check").start();
    }

    /** 下载 APK 到 dest；成功返回 true。 */
    public static boolean download(String url, File dest) {
        HttpURLConnection conn = null;
        File tmp = new File(dest.getPath() + ".part");
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setConnectTimeout(TIMEOUT_MS);
            conn.setReadTimeout(15000);
            conn.setInstanceFollowRedirects(true);
            conn.setRequestProperty("User-Agent", "csmetro-widget");
            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "download http " + code);
                return false;
            }
            long expected = conn.getContentLengthLong();
            long total = 0;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    total += n;
                }
            }
            if (total <= 0 || (expected > 0 && total != expected)) {
                Log.w(TAG, "download size mismatch total=" + total + " expected=" + expected);
                tmp.delete();
                return false;
            }
            if (dest.exists()) {
                dest.delete();
            }
            boolean renamed = tmp.renameTo(dest);
            Log.i(TAG, "downloaded " + total + " bytes renamed=" + renamed);
            return renamed;
        } catch (Exception e) {
            Log.w(TAG, "download failed", e);
            tmp.delete();
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 调起系统安装器安装 APK。MIUI 12（Android 12）会拒绝 PackageInstaller 会话安装
     * （「sdk version too low」），统一走 content:// + ACTION_VIEW 兼容新旧系统。
     */
    public static void install(Context ctx, File apk) {
        Uri uri = UpdateApkProvider.uriFor(apk);
        Intent intent = new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(intent);
        } catch (Exception e) {
            Log.w(TAG, "start installer failed", e);
            new Handler(Looper.getMainLooper()).post(() ->
                    android.widget.Toast.makeText(ctx.getApplicationContext(),
                            "无法打开系统安装界面", android.widget.Toast.LENGTH_SHORT).show());
        }
    }
}
