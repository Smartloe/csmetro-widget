package com.chenxiray.csmetrowidget;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.PackageInstaller;
import android.app.PendingIntent;
import android.os.Handler;
import android.os.Looper;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

/** 从 GitHub Release 检查、下载并安装新版 APK。 */
public final class Updater {
    public static final String GITHUB_REPO = "Smartloe/csmetro-widget";
    public static final String LATEST_RELEASE_URL =
            "https://api.github.com/repos/" + GITHUB_REPO + "/releases/latest";
    public static final String ACTION_INSTALL_RESULT = "com.chenxiray.csmetrowidget.INSTALL_RESULT";
    private static final int TIMEOUT_MS = 5000;

    private Updater() {
    }

    public static final class ReleaseInfo {
        public int versionCode;
        public String versionName;
        public String apkUrl;
    }

    /** 解析 GitHub latest release JSON；缺少可用字段时返回 null。 */
    public static ReleaseInfo parseLatest(String json) {
        if (json == null || json.isEmpty()) {
            return null;
        }
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            String tag = string(root, "tag_name");
            if (!tag.startsWith("v") || tag.length() < 2) {
                return null;
            }
            int versionCode = -1;
            String body = string(root, "body");
            for (String line : body.split("\\r?\\n")) {
                if (line.startsWith("versionCode=")) {
                    versionCode = Integer.parseInt(line.substring("versionCode=".length()).trim());
                    break;
                }
            }
            if (versionCode <= 0) {
                return null;
            }
            String apkUrl = null;
            JsonElement assetsEl = root.get("assets");
            if (assetsEl != null && assetsEl.isJsonArray()) {
                JsonArray assets = assetsEl.getAsJsonArray();
                for (JsonElement el : assets) {
                    if (!el.isJsonObject()) {
                        continue;
                    }
                    JsonObject a = el.getAsJsonObject();
                    String name = string(a, "name");
                    String url = string(a, "browser_download_url");
                    if (name.endsWith(".apk") && !url.isEmpty()) {
                        apkUrl = url;
                        break;
                    }
                }
            }
            if (apkUrl == null) {
                return null;
            }
            ReleaseInfo info = new ReleaseInfo();
            info.versionCode = versionCode;
            info.versionName = tag.substring(1);
            info.apkUrl = apkUrl;
            return info;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String string(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e == null || e.isJsonNull() ? "" : e.getAsString();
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
     * 后台检查最新 Release。只要检查完成就会在主线程回调：有新版传入 info，已是最新或失败传 null。
     */
    public static void checkAsync(Context ctx, Consumer<ReleaseInfo> cb) {
        final Context appCtx = ctx.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            ReleaseInfo result = null;
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(LATEST_RELEASE_URL).openConnection();
                conn.setConnectTimeout(TIMEOUT_MS);
                conn.setReadTimeout(TIMEOUT_MS);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "csmetro-widget");
                if (conn.getResponseCode() == 200) {
                    ReleaseInfo latest = parseLatest(readString(conn.getInputStream()));
                    if (latest != null && latest.versionCode > installedVersionCode(appCtx)) {
                        result = latest;
                    }
                }
            } catch (Exception ignored) {
                // 检查更新失败不影响正常使用
            } finally {
                if (conn != null) {
                    conn.disconnect();
                }
            }
            final ReleaseInfo out = result;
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
            if (conn.getResponseCode() != 200) {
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
                tmp.delete();
                return false;
            }
            if (dest.exists()) {
                dest.delete();
            }
            return tmp.renameTo(dest);
        } catch (Exception e) {
            tmp.delete();
            return false;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /** 通过 PackageInstaller 会话安装 APK，系统会弹出确认界面。 */
    public static void install(Context ctx, File apk) {
        PackageInstaller installer = ctx.getSystemService(PackageInstaller.class);
        if (installer == null) {
            return;
        }
        int sessionId = -1;
        try {
            PackageInstaller.SessionParams params =
                    new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setSize(apk.length());
            sessionId = installer.createSession(params);
            Intent intent = new Intent(ctx, InstallResultReceiver.class).setAction(ACTION_INSTALL_RESULT);
            PendingIntent pending = PendingIntent.getBroadcast(ctx, sessionId, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_MUTABLE);
            try (PackageInstaller.Session session = installer.openSession(sessionId);
                 FileInputStream in = new FileInputStream(apk);
                 OutputStream out = session.openWrite("base.apk", 0, apk.length())) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                session.fsync(out);
                session.commit(pending.getIntentSender());
            }
        } catch (Exception e) {
            if (sessionId != -1) {
                try {
                    installer.abandonSession(sessionId);
                } catch (Exception ignored) {
                    // 清理失败无需处理
                }
            }
            InstallResultReceiver.toast(ctx, "安装启动失败：" + e.getMessage());
        }
    }

    private static String readString(InputStream in) throws IOException {
        try (InputStream input = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] b = new byte[4096];
            int n;
            while ((n = input.read(b)) > 0) {
                buf.write(b, 0, n);
            }
            return new String(buf.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
